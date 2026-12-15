/*
 * Sonance Pure-C UAC 1.0 / 2.0 User-Space Isochronous USB Audio Engine
 * Zero external dependencies (no libusb, no C++ STL) — uses Linux usbdevfs directly.
 * Supports:
 * - UAC 1.0 (Full-Speed) & UAC 2.0 (High-Speed) up to 384 kHz / 32-bit PCM
 * - Exact 16.16 fixed-point fractional packet sizing (e.g. 44.1 kHz @ 8000 uframes/s)
 * - Optional Async ISO IN feedback endpoint (16.16 HS / 10.14 FS)
 * - Bit-exact PCM packing (16 / 24-packed / 32-bit / Float -> 2/3/4-byte DAC slots)
 * - Smooth 4ms pop-free fade on start/pause/underrun
 * - Non-blocking poll() + REAPURBNDELAY for instant clean shutdown & unplug handling
 */

#include <jni.h>
#include <stdint.h>
#include <stdbool.h>
#include <stdlib.h>
#include <string.h>
#include <stdatomic.h>
#include <errno.h>
#include <unistd.h>
#include <pthread.h>
#include <poll.h>
#include <time.h>
#include <sys/ioctl.h>
#include <sys/prctl.h>
#include <sys/resource.h>
#include <sys/syscall.h>
#include <linux/usbdevice_fs.h>
#include <android/log.h>

#define TAG "SonanceUAC"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

#define NUM_OUT_URBS       16
#define NUM_FB_URBS        2
#define PKTS_PER_URB_HS    128
#define PKTS_PER_URB_FS    24

#define SRC_ENC_PCM_16     1
#define SRC_ENC_PCM_24     2
#define SRC_ENC_PCM_32     3
#define SRC_ENC_PCM_FLOAT  4

typedef struct {
    struct usbdevfs_urb *urb;
    uint8_t *buf;
    int submitted;
    int is_feedback;
} UrbSlot;

typedef struct {
    int fd;
    int ep_out;
    int ep_fb;
    int max_pkt_size;
    int pkts_per_sec;
    int sample_rate;
    int channels;
    int slot_bytes;      /* 2, 3, or 4 bytes per sample on USB wire */
    int bit_depth;       /* 16, 24, or 32 */
    int frame_bytes;     /* channels * slot_bytes */
    int is_high_speed;
    int pkts_per_urb;

    /* 16.16 fixed-point frames per ISO packet */
    uint32_t nominal_q16;
    _Atomic uint32_t current_q16;
    uint32_t frac_acc;

    /* Lock-free SPSC ring buffer storing wire-ready PCM frames */
    uint8_t *ring;
    uint32_t ring_frames;     /* power of 2 */
    uint32_t ring_mask;
    _Atomic uint64_t write_pos; /* in frames */
    _Atomic uint64_t read_pos;  /* in frames */

    /* Playback state */
    _Atomic int running;
    _Atomic int stop_req;
    _Atomic int device_lost;
    _Atomic int paused;
    _Atomic int prebuffering; /* wait for ~32ms pre-roll before draining to prevent initial/seek underrun */
    _Atomic int init_status; /* 0 = pending, 1 = ok, <0 = error */
    uint32_t preroll_frames;
    _Atomic uint64_t frames_played;
    _Atomic uint32_t gain_bits; /* IEEE-754 float bits */
    float fade_env;             /* 0.0 .. 1.0 smooth ramp to prevent pops */
    float fade_step;

    UrbSlot out_urbs[NUM_OUT_URBS];
    UrbSlot fb_urbs[NUM_FB_URBS];

    pthread_t thread;
    int thread_started;
    _Atomic int io_tid;
    uint64_t underrun_events;
    uint64_t last_diag_ms;
} UacContext;

static uint64_t monotonic_ms(void) {
    struct timespec ts;
    if (clock_gettime(CLOCK_MONOTONIC, &ts) != 0) return 0;
    return (uint64_t)ts.tv_sec * 1000ULL + (uint64_t)(ts.tv_nsec / 1000000L);
}

static int elevate_audio_thread(void) {
    prctl(PR_SET_NAME, "SonanceUacIO", 0, 0, 0);
    /*
     * Linux setpriority() fails with EACCES (leaving nice at 0!) if the requested
     * value exceeds RLIMIT_NICE. Step down from -19 (THREAD_PRIORITY_URGENT_AUDIO)
     * to -10 so we always achieve the highest priority permitted by Android.
     */
    static const int targets[] = { -19, -18, -16, -14, -10 };
    for (size_t i = 0; i < sizeof(targets) / sizeof(targets[0]); i++) {
        if (setpriority(PRIO_PROCESS, 0, targets[i]) == 0) {
            break;
        }
    }
    errno = 0;
    int actual = getpriority(PRIO_PROCESS, 0);
    return (errno == 0) ? actual : 0;
}

static inline float load_gain(const UacContext *ctx) {
    uint32_t bits = atomic_load_explicit(&ctx->gain_bits, memory_order_relaxed);
    float g;
    memcpy(&g, &bits, sizeof(g));
    return g;
}

static inline void store_gain(UacContext *ctx, float g) {
    uint32_t bits;
    memcpy(&bits, &g, sizeof(bits));
    atomic_store_explicit(&ctx->gain_bits, bits, memory_order_relaxed);
}

static uint32_t next_pow2(uint32_t v) {
    if (v < 256) return 256;
    v--;
    v |= v >> 1;
    v |= v >> 2;
    v |= v >> 4;
    v |= v >> 8;
    v |= v >> 16;
    return v + 1;
}

static inline void scale_wire_frame(uint8_t *frame, int channels, int slot_bytes, float env) {
    if (env >= 0.9999f) return;
    if (env <= 0.0001f) {
        memset(frame, 0, (size_t)(channels * slot_bytes));
        return;
    }
    for (int c = 0; c < channels; c++) {
        uint8_t *p = frame + c * slot_bytes;
        if (slot_bytes == 2) {
            int16_t s = (int16_t)((uint16_t)p[0] | ((uint16_t)p[1] << 8));
            int32_t v = (int32_t)((double)s * (double)env);
            if (v > 32767) v = 32767;
            else if (v < -32768) v = -32768;
            p[0] = (uint8_t)(v & 0xFF);
            p[1] = (uint8_t)((v >> 8) & 0xFF);
        } else if (slot_bytes == 3) {
            int32_t s = ((int32_t)p[0]) | ((int32_t)p[1] << 8) | ((int32_t)(int8_t)p[2] << 16);
            int32_t v = (int32_t)((double)s * (double)env);
            if (v > 8388607) v = 8388607;
            else if (v < -8388608) v = -8388608;
            p[0] = (uint8_t)(v & 0xFF);
            p[1] = (uint8_t)((v >> 8) & 0xFF);
            p[2] = (uint8_t)((v >> 16) & 0xFF);
        } else {
            int32_t s = (int32_t)((uint32_t)p[0] | ((uint32_t)p[1] << 8) |
                                  ((uint32_t)p[2] << 16) | ((uint32_t)p[3] << 24));
            int64_t v = (int64_t)((double)s * (double)env);
            if (v > 2147483647LL) v = 2147483647LL;
            else if (v < -2147483648LL) v = -2147483648LL;
            uint32_t u = (uint32_t)(int32_t)v;
            p[0] = (uint8_t)(u & 0xFF);
            p[1] = (uint8_t)((u >> 8) & 0xFF);
            p[2] = (uint8_t)((u >> 16) & 0xFF);
            p[3] = (uint8_t)((u >> 24) & 0xFF);
        }
    }
}

static void fill_out_urb(UacContext *ctx, UrbSlot *slot) {
    struct usbdevfs_urb *urb = slot->urb;
    uint32_t q16 = atomic_load_explicit(&ctx->current_q16, memory_order_relaxed);
    int paused = atomic_load_explicit(&ctx->paused, memory_order_relaxed);
    int max_frames_pkt = ctx->max_pkt_size / ctx->frame_bytes;
    if (max_frames_pkt < 1) max_frames_pkt = 1;

    uint64_t wpos = atomic_load_explicit(&ctx->write_pos, memory_order_acquire);
    uint64_t rpos = atomic_load_explicit(&ctx->read_pos, memory_order_relaxed);
    uint64_t avail = (wpos >= rpos) ? (wpos - rpos) : 0;

    if (!paused && atomic_load_explicit(&ctx->prebuffering, memory_order_relaxed)) {
        if (avail >= ctx->preroll_frames) {
            atomic_store_explicit(&ctx->prebuffering, 0, memory_order_relaxed);
        } else {
            paused = 1; /* hold silence cleanly until pre-roll watermark is reached */
        }
    }

    uint32_t total_bytes = 0;
    uint32_t frames_consumed = 0;

    for (int i = 0; i < ctx->pkts_per_urb; i++) {
        ctx->frac_acc += q16;
        int nframes = (int)(ctx->frac_acc >> 16);
        ctx->frac_acc &= 0xFFFFu;
        if (nframes > max_frames_pkt) nframes = max_frames_pkt;
        if (nframes < 0) nframes = 0;

        int pkt_bytes = nframes * ctx->frame_bytes;
        urb->iso_frame_desc[i].length = (unsigned int)pkt_bytes;
        urb->iso_frame_desc[i].actual_length = 0;
        urb->iso_frame_desc[i].status = 0;

        uint8_t *dst = slot->buf + total_bytes;
        if (paused || avail == 0) {
            memset(dst, 0, (size_t)pkt_bytes);
            if (ctx->fade_env > 0.0f) {
                ctx->fade_env -= ctx->fade_step * (float)nframes;
                if (ctx->fade_env < 0.0f) ctx->fade_env = 0.0f;
            }
        } else {
            int take = (avail >= (uint64_t)nframes) ? nframes : (int)avail;
            if (take > 0) {
                if (ctx->fade_env >= 0.9999f) {
                    /* Fast path: contiguous block memcpy (at most 2 chunks across ring wrap) */
                    int rem = take;
                    uint8_t *out_p = dst;
                    while (rem > 0) {
                        uint32_t idx = (uint32_t)((rpos + frames_consumed) & ctx->ring_mask);
                        uint32_t contig = ctx->ring_frames - idx;
                        int chunk = (rem < (int)contig) ? rem : (int)contig;
                        size_t bytes = (size_t)chunk * (size_t)ctx->frame_bytes;
                        memcpy(out_p, ctx->ring + (size_t)idx * ctx->frame_bytes, bytes);
                        out_p += bytes;
                        frames_consumed += (uint32_t)chunk;
                        rem -= chunk;
                    }
                } else {
                    for (int f = 0; f < take; f++) {
                        uint32_t idx = (uint32_t)((rpos + frames_consumed) & ctx->ring_mask);
                        uint8_t *out_f = dst + f * ctx->frame_bytes;
                        memcpy(out_f, ctx->ring + (size_t)idx * ctx->frame_bytes, (size_t)ctx->frame_bytes);
                        if (ctx->fade_env < 1.0f) {
                            ctx->fade_env += ctx->fade_step;
                            if (ctx->fade_env > 1.0f) ctx->fade_env = 1.0f;
                            scale_wire_frame(out_f, ctx->channels, ctx->slot_bytes, ctx->fade_env);
                        }
                        frames_consumed++;
                    }
                }
            }
            avail -= (uint64_t)take;
            if (take < nframes) {
                /* Underrun tail: pad silence smoothly without locking into a long prebuffer stall */
                memset(dst + take * ctx->frame_bytes, 0, (size_t)((nframes - take) * ctx->frame_bytes));
                ctx->fade_env = 0.0f;
                ctx->underrun_events++;
            }
        }
        total_bytes += (uint32_t)pkt_bytes;
    }

    if (frames_consumed > 0) {
        atomic_store_explicit(&ctx->read_pos, rpos + frames_consumed, memory_order_release);
        atomic_fetch_add_explicit(&ctx->frames_played, frames_consumed, memory_order_relaxed);
    }

    urb->buffer = slot->buf;
    urb->buffer_length = (int)total_bytes;
    urb->number_of_packets = ctx->pkts_per_urb;
    urb->flags = USBDEVFS_URB_ISO_ASAP;
}

static void handle_feedback_urb(UacContext *ctx, UrbSlot *slot) {
    struct usbdevfs_urb *urb = slot->urb;
    if (urb->iso_frame_desc[0].status == 0) {
        unsigned int len = urb->iso_frame_desc[0].actual_length;
        uint32_t fb_q16 = 0;
        if (ctx->is_high_speed && len >= 4) {
            /* UAC 2.0 High-Speed: 16.16 fixed-point frames per microframe (or per interval) */
            uint32_t raw = (uint32_t)slot->buf[0] | ((uint32_t)slot->buf[1] << 8) |
                           ((uint32_t)slot->buf[2] << 16) | ((uint32_t)slot->buf[3] << 24);
            /* Scale if bInterval > 1 (packets_per_sec < 8000) */
            int mult = (ctx->pkts_per_sec > 0 && ctx->pkts_per_sec < 8000) ? (8000 / ctx->pkts_per_sec) : 1;
            fb_q16 = raw * (uint32_t)mult;
        } else if (len >= 3) {
            /* UAC 1.0 Full-Speed: 10.14 fixed-point -> shift left 2 to 16.16 */
            uint32_t raw = (uint32_t)slot->buf[0] | ((uint32_t)slot->buf[1] << 8) |
                           ((uint32_t)slot->buf[2] << 16);
            fb_q16 = raw << 2;
        }
        /* Sanity clamp within ±4% of nominal to protect against quirky DAC firmware */
        uint32_t lo = (uint32_t)((uint64_t)ctx->nominal_q16 * 96 / 100);
        uint32_t hi = (uint32_t)((uint64_t)ctx->nominal_q16 * 104 / 100);
        if (fb_q16 >= lo && fb_q16 <= hi) {
            /* Smooth IIR filter (7/8 old + 1/8 new) for jitter-free clock tracking */
            uint32_t cur = atomic_load_explicit(&ctx->current_q16, memory_order_relaxed);
            uint32_t filtered = (uint32_t)(((uint64_t)cur * 7 + fb_q16) >> 3);
            atomic_store_explicit(&ctx->current_q16, filtered, memory_order_relaxed);
        }
    }
}

static int submit_slot(UacContext *ctx, UrbSlot *slot) {
    if (slot->is_feedback) {
        slot->urb->iso_frame_desc[0].length = ctx->is_high_speed ? 4 : 3;
        slot->urb->iso_frame_desc[0].actual_length = 0;
        slot->urb->iso_frame_desc[0].status = 0;
        slot->urb->flags = USBDEVFS_URB_ISO_ASAP;
    } else {
        fill_out_urb(ctx, slot);
    }
    int rc = ioctl(ctx->fd, USBDEVFS_SUBMITURB, slot->urb);
    if (rc == 0) {
        slot->submitted = 1;
        return 0;
    }
    return -errno;
}

static void *uac_io_thread(void *arg) {
    UacContext *ctx = (UacContext *)arg;
    int tid = (int)syscall(SYS_gettid);
    atomic_store_explicit(&ctx->io_tid, tid, memory_order_release);
    int actual_nice = elevate_audio_thread();

    int active_urbs = 0;
    int first_err = 0;
    for (int i = 0; i < NUM_OUT_URBS; i++) {
        int rc = submit_slot(ctx, &ctx->out_urbs[i]);
        if (rc == 0) active_urbs++;
        else {
            if (first_err == 0) first_err = rc;
            LOGE("Initial OUT URB %d submit failed: %d", i, rc);
            if (rc == -ENODEV) break;
        }
    }
    if (active_urbs > 0 && ctx->ep_fb > 0) {
        for (int i = 0; i < NUM_FB_URBS; i++) {
            if (submit_slot(ctx, &ctx->fb_urbs[i]) == 0) active_urbs++;
        }
    }

    if (active_urbs == 0) {
        LOGE("No URBs could be submitted (err=%d); exiting UAC thread", first_err);
        if (first_err == -ENODEV) {
            atomic_store_explicit(&ctx->device_lost, 1, memory_order_release);
        }
        atomic_store_explicit(&ctx->init_status, first_err != 0 ? first_err : -EIO, memory_order_release);
        goto exit_loop;
    }
    atomic_store_explicit(&ctx->init_status, 1, memory_order_release);

    LOGI("UAC IO thread active: tid=%d nice=%d %dHz %dch %dB-slot maxPkt=%d pkts/s=%d pkts/urb=%d urbs=%d fb=0x%02x",
         tid, actual_nice, ctx->sample_rate, ctx->channels, ctx->slot_bytes,
         ctx->max_pkt_size, ctx->pkts_per_sec, ctx->pkts_per_urb, active_urbs, ctx->ep_fb);

    struct pollfd pfd;
    pfd.fd = ctx->fd;
    pfd.events = POLLOUT;

    int zero_urb_retries = 0;
    uint64_t last_loop_ms = monotonic_ms();
    ctx->underrun_events = 0;
    ctx->last_diag_ms = last_loop_ms;

    while (!atomic_load_explicit(&ctx->stop_req, memory_order_relaxed)) {
        /* Retry any URB slot that previously hit a transient submit error (never permanently leak slots) */
        for (int i = 0; i < NUM_OUT_URBS; i++) {
            if (!ctx->out_urbs[i].submitted) {
                int src = submit_slot(ctx, &ctx->out_urbs[i]);
                if (src == 0) {
                    active_urbs++;
                } else if (src == -ENODEV || src == -ESHUTDOWN) {
                    LOGW("USB device disconnected on slot recovery (%d)", src);
                    atomic_store_explicit(&ctx->device_lost, 1, memory_order_release);
                    goto exit_loop;
                }
            }
        }

        if (active_urbs <= 0) {
            if (++zero_urb_retries > 250) {
                LOGE("All URBs lost after transient retries; exiting UAC loop");
                break;
            }
            usleep(2000);
            continue;
        }
        zero_urb_retries = 0;

        pfd.revents = 0;
        int prc = poll(&pfd, 1, 20);
        uint64_t now_ms = monotonic_ms();
        uint64_t gap_ms = (now_ms >= last_loop_ms) ? (now_ms - last_loop_ms) : 0;
        last_loop_ms = now_ms;
        if (gap_ms > 120 && (now_ms - ctx->last_diag_ms) >= 5000) {
            LOGW("UAC IO scheduling gap=%llums underruns=%llu active_urbs=%d",
                 (unsigned long long)gap_ms,
                 (unsigned long long)ctx->underrun_events,
                 active_urbs);
            ctx->last_diag_ms = now_ms;
        } else if (ctx->underrun_events > 0 && (now_ms - ctx->last_diag_ms) >= 5000) {
            LOGW("UAC ring underrun events=%llu (upstream decoder/sink starvation)",
                 (unsigned long long)ctx->underrun_events);
            ctx->underrun_events = 0;
            ctx->last_diag_ms = now_ms;
        }
        if (prc < 0) {
            if (errno == EINTR) continue;
            LOGE("poll error: %d", errno);
            break;
        }
        if (pfd.revents & (POLLHUP | POLLNVAL)) {
            LOGW("USB device poll hangup/nval (unplugged)");
            if (!atomic_load_explicit(&ctx->stop_req, memory_order_relaxed)) {
                atomic_store_explicit(&ctx->device_lost, 1, memory_order_release);
            }
            break;
        }
        if (prc == 0 && !(pfd.revents & POLLERR)) continue;
        if ((pfd.revents & POLLERR) && !(pfd.revents & POLLOUT)) {
            /* Transient bus/power-state POLLERR without POLLHUP: reap below to verify if ENODEV */
            LOGW("Transient POLLERR on usbdevfs fd; checking URBs");
        }

        /* Reap all completed URBs without blocking */
        for (;;) {
            struct usbdevfs_urb *reaped = NULL;
            int rrc = ioctl(ctx->fd, USBDEVFS_REAPURBNDELAY, &reaped);
            if (rrc < 0) {
                if (errno == EAGAIN) break;
                if (errno == ENODEV || errno == ESHUTDOWN) {
                    LOGW("USB device disconnected (errno=%d)", errno);
                    if (!atomic_load_explicit(&ctx->stop_req, memory_order_relaxed)) {
                        atomic_store_explicit(&ctx->device_lost, 1, memory_order_release);
                    }
                    goto exit_loop;
                }
                break;
            }
            if (!reaped) break;
            UrbSlot *slot = (UrbSlot *)reaped->usercontext;
            if (!slot) continue;
            slot->submitted = 0;
            active_urbs--;

            if (slot->is_feedback) {
                handle_feedback_urb(ctx, slot);
            }

            if (!atomic_load_explicit(&ctx->stop_req, memory_order_relaxed)) {
                int src = submit_slot(ctx, slot);
                if (src == 0) {
                    active_urbs++;
                } else if (src == -ENODEV || src == -ESHUTDOWN) {
                    LOGW("USB device disconnected on resubmit (%d)", src);
                    atomic_store_explicit(&ctx->device_lost, 1, memory_order_release);
                    goto exit_loop;
                } else {
                    LOGW("Transient URB submit error %d; will retry slot", src);
                }
            }
        }
    }

exit_loop:
    /* Discard any still in-flight URBs and drain them */
    for (int i = 0; i < NUM_OUT_URBS; i++) {
        if (ctx->out_urbs[i].submitted) {
            ioctl(ctx->fd, USBDEVFS_DISCARDURB, ctx->out_urbs[i].urb);
        }
    }
    for (int i = 0; i < NUM_FB_URBS; i++) {
        if (ctx->fb_urbs[i].submitted) {
            ioctl(ctx->fd, USBDEVFS_DISCARDURB, ctx->fb_urbs[i].urb);
        }
    }
    int drain_tries = 0;
    while (active_urbs > 0 && drain_tries < 40) {
        struct usbdevfs_urb *reaped = NULL;
        if (ioctl(ctx->fd, USBDEVFS_REAPURBNDELAY, &reaped) == 0 && reaped) {
            UrbSlot *slot = (UrbSlot *)reaped->usercontext;
            if (slot && slot->submitted) {
                slot->submitted = 0;
                active_urbs--;
            }
        } else {
            if (errno == ENODEV) break;
            usleep(1000);
            drain_tries++;
        }
    }

    atomic_store_explicit(&ctx->io_tid, 0, memory_order_release);
    atomic_store_explicit(&ctx->running, 0, memory_order_release);
    LOGI("UAC IO thread exited cleanly");
    return NULL;
}

static void free_stream_resources(UacContext *ctx) {
    for (int i = 0; i < NUM_OUT_URBS; i++) {
        free(ctx->out_urbs[i].urb);
        free(ctx->out_urbs[i].buf);
        ctx->out_urbs[i].urb = NULL;
        ctx->out_urbs[i].buf = NULL;
        ctx->out_urbs[i].submitted = 0;
    }
    for (int i = 0; i < NUM_FB_URBS; i++) {
        free(ctx->fb_urbs[i].urb);
        free(ctx->fb_urbs[i].buf);
        ctx->fb_urbs[i].urb = NULL;
        ctx->fb_urbs[i].buf = NULL;
        ctx->fb_urbs[i].submitted = 0;
    }
    free(ctx->ring);
    ctx->ring = NULL;
}

static void stop_internal(UacContext *ctx) {
    if (!ctx) return;
    atomic_store_explicit(&ctx->stop_req, 1, memory_order_release);
    if (ctx->thread_started) {
        pthread_join(ctx->thread, NULL);
        ctx->thread_started = 0;
    }
    atomic_store_explicit(&ctx->running, 0, memory_order_release);
    free_stream_resources(ctx);
}

JNIEXPORT jlong JNICALL
Java_com_sonance_player_playback_uac_UacNative_nativeCreate(JNIEnv *env, jclass clazz) {
    (void)env;
    (void)clazz;
    UacContext *ctx = (UacContext *)calloc(1, sizeof(UacContext));
    if (!ctx) return 0;
    store_gain(ctx, 1.0f);
    return (jlong)(uintptr_t)ctx;
}

JNIEXPORT jint JNICALL
Java_com_sonance_player_playback_uac_UacNative_nativeStart(
        JNIEnv *env, jclass clazz, jlong handle,
        jint fd, jint ep_out, jint max_pkt_size, jint pkts_per_sec,
        jint sample_rate, jint channels, jint slot_bytes, jint bit_depth,
        jint ep_fb, jboolean is_high_speed) {
    (void)env;
    (void)clazz;
    UacContext *ctx = (UacContext *)(uintptr_t)handle;
    if (!ctx || fd < 0 || ep_out <= 0 || max_pkt_size <= 0 || pkts_per_sec <= 0 ||
        sample_rate <= 0 || channels <= 0 || (slot_bytes != 2 && slot_bytes != 3 && slot_bytes != 4)) {
        return -EINVAL;
    }

    stop_internal(ctx);

    ctx->fd = fd;
    ctx->ep_out = ep_out;
    ctx->ep_fb = ep_fb;
    ctx->max_pkt_size = max_pkt_size;
    ctx->pkts_per_sec = pkts_per_sec;
    ctx->sample_rate = sample_rate;
    ctx->channels = channels;
    ctx->slot_bytes = slot_bytes;
    ctx->bit_depth = bit_depth;
    ctx->frame_bytes = channels * slot_bytes;
    ctx->is_high_speed = is_high_speed ? 1 : 0;
    /*
     * Choose packets per URB so each URB covers ~16ms (HS) or ~24ms (FS),
     * giving 256ms–384ms of in-flight hardware ISO buffering and halving background wakeups.
     * Align HS packet count to multiples of 8 (1ms frame boundary) for xHCI stability.
     */
    int desired_pkts;
    if (is_high_speed) {
        desired_pkts = (pkts_per_sec * 16) / 1000;
        desired_pkts = ((desired_pkts + 7) / 8) * 8;
        if (desired_pkts < 16) desired_pkts = 16;
        if (desired_pkts > PKTS_PER_URB_HS) desired_pkts = PKTS_PER_URB_HS;
    } else {
        desired_pkts = (pkts_per_sec * 24) / 1000;
        if (desired_pkts < 8) desired_pkts = 8;
        if (desired_pkts > PKTS_PER_URB_FS) desired_pkts = PKTS_PER_URB_FS;
    }
    ctx->pkts_per_urb = desired_pkts;

    ctx->nominal_q16 = (uint32_t)(((uint64_t)sample_rate << 16) / (uint64_t)pkts_per_sec);
    atomic_store_explicit(&ctx->current_q16, ctx->nominal_q16, memory_order_relaxed);
    ctx->frac_acc = 0;

    /* ~2000 ms target -> pow2 (~2.7-3.0s) ring buffer to absorb heavy UI/screen-off stalls */
    uint32_t target_frames = (uint32_t)((uint64_t)sample_rate * 2000 / 1000);
    ctx->ring_frames = next_pow2(target_frames);
    ctx->ring_mask = ctx->ring_frames - 1;
    ctx->ring = (uint8_t *)calloc(ctx->ring_frames, (size_t)ctx->frame_bytes);
    if (!ctx->ring) return -ENOMEM;

    ctx->preroll_frames = (uint32_t)((uint64_t)sample_rate * 32 / 1000);
    atomic_store_explicit(&ctx->write_pos, 0, memory_order_relaxed);
    atomic_store_explicit(&ctx->read_pos, 0, memory_order_relaxed);
    atomic_store_explicit(&ctx->frames_played, 0, memory_order_relaxed);
    atomic_store_explicit(&ctx->paused, 0, memory_order_relaxed);
    atomic_store_explicit(&ctx->prebuffering, 1, memory_order_relaxed);
    atomic_store_explicit(&ctx->stop_req, 0, memory_order_relaxed);

    ctx->fade_env = 0.0f;
    float fade_frames = (float)sample_rate * 0.004f; /* 4 ms */
    ctx->fade_step = (fade_frames > 1.0f) ? (1.0f / fade_frames) : 1.0f;

    size_t urb_sz = sizeof(struct usbdevfs_urb) +
                    (size_t)ctx->pkts_per_urb * sizeof(struct usbdevfs_iso_packet_desc);
    size_t buf_sz = (size_t)ctx->pkts_per_urb * (size_t)ctx->max_pkt_size;

    for (int i = 0; i < NUM_OUT_URBS; i++) {
        struct usbdevfs_urb *u = (struct usbdevfs_urb *)calloc(1, urb_sz);
        uint8_t *b = (uint8_t *)calloc(1, buf_sz);
        if (!u || !b) {
            free(u);
            free(b);
            free_stream_resources(ctx);
            return -ENOMEM;
        }
        u->type = USBDEVFS_URB_TYPE_ISO;
        u->endpoint = (unsigned char)ctx->ep_out;
        u->buffer = b;
        u->buffer_length = (int)buf_sz;
        u->number_of_packets = ctx->pkts_per_urb;
        u->usercontext = &ctx->out_urbs[i];
        ctx->out_urbs[i].urb = u;
        ctx->out_urbs[i].buf = b;
        ctx->out_urbs[i].submitted = 0;
        ctx->out_urbs[i].is_feedback = 0;
    }

    if (ctx->ep_fb > 0) {
        size_t fb_urb_sz = sizeof(struct usbdevfs_urb) + sizeof(struct usbdevfs_iso_packet_desc);
        for (int i = 0; i < NUM_FB_URBS; i++) {
            struct usbdevfs_urb *u = (struct usbdevfs_urb *)calloc(1, fb_urb_sz);
            uint8_t *b = (uint8_t *)calloc(1, 8);
            if (!u || !b) {
                free(u);
                free(b);
                free_stream_resources(ctx);
                return -ENOMEM;
            }
            u->type = USBDEVFS_URB_TYPE_ISO;
            u->endpoint = (unsigned char)(ctx->ep_fb | 0x80);
            u->buffer = b;
            u->buffer_length = is_high_speed ? 4 : 3;
            u->number_of_packets = 1;
            u->usercontext = &ctx->fb_urbs[i];
            ctx->fb_urbs[i].urb = u;
            ctx->fb_urbs[i].buf = b;
            ctx->fb_urbs[i].submitted = 0;
            ctx->fb_urbs[i].is_feedback = 1;
        }
    }

    atomic_store_explicit(&ctx->device_lost, 0, memory_order_release);
    atomic_store_explicit(&ctx->running, 1, memory_order_release);
    atomic_store_explicit(&ctx->init_status, 0, memory_order_release);
    if (pthread_create(&ctx->thread, NULL, uac_io_thread, ctx) != 0) {
        atomic_store_explicit(&ctx->running, 0, memory_order_release);
        free_stream_resources(ctx);
        return -EAGAIN;
    }
    ctx->thread_started = 1;

    /* Wait briefly for initial URB submission result so caller knows immediately if ep failed.
     * If a quirky xHCI controller rejects 128-packet URBs (e.g. -EINVAL/-ENOMEM), retry once with 64. */
    int start_rc = 0;
    for (int w = 0; w < 60; w++) {
        int st = atomic_load_explicit(&ctx->init_status, memory_order_acquire);
        if (st > 0) return 0;
        if (st < 0) {
            start_rc = st;
            stop_internal(ctx);
            break;
        }
        usleep(1000);
    }
    if (start_rc < 0 && start_rc != -ENODEV && ctx->pkts_per_urb > 64) {
        LOGW("Initial start failed (%d) with pkts_per_urb=%d; retrying with 64", start_rc, ctx->pkts_per_urb);
        ctx->pkts_per_urb = 64;
        ctx->ring = (uint8_t *)calloc(ctx->ring_frames, (size_t)ctx->frame_bytes);
        if (!ctx->ring) return -ENOMEM;
        atomic_store_explicit(&ctx->write_pos, 0, memory_order_relaxed);
        atomic_store_explicit(&ctx->read_pos, 0, memory_order_relaxed);
        atomic_store_explicit(&ctx->frames_played, 0, memory_order_relaxed);
        atomic_store_explicit(&ctx->paused, 0, memory_order_relaxed);
        atomic_store_explicit(&ctx->prebuffering, 1, memory_order_relaxed);
        atomic_store_explicit(&ctx->stop_req, 0, memory_order_relaxed);
        size_t fb_urb_sz2 = sizeof(struct usbdevfs_urb) +
                            (size_t)ctx->pkts_per_urb * sizeof(struct usbdevfs_iso_packet_desc);
        size_t fb_buf_sz2 = (size_t)ctx->pkts_per_urb * (size_t)ctx->max_pkt_size;
        for (int i = 0; i < NUM_OUT_URBS; i++) {
            struct usbdevfs_urb *u = (struct usbdevfs_urb *)calloc(1, fb_urb_sz2);
            uint8_t *b = (uint8_t *)calloc(1, fb_buf_sz2);
            if (!u || !b) {
                free(u);
                free(b);
                free_stream_resources(ctx);
                return -ENOMEM;
            }
            u->type = USBDEVFS_URB_TYPE_ISO;
            u->endpoint = (unsigned char)ctx->ep_out;
            u->buffer = b;
            u->buffer_length = (int)fb_buf_sz2;
            u->number_of_packets = ctx->pkts_per_urb;
            u->usercontext = &ctx->out_urbs[i];
            ctx->out_urbs[i].urb = u;
            ctx->out_urbs[i].buf = b;
            ctx->out_urbs[i].submitted = 0;
            ctx->out_urbs[i].is_feedback = 0;
        }
        if (ctx->ep_fb > 0) {
            size_t fbsz = sizeof(struct usbdevfs_urb) + sizeof(struct usbdevfs_iso_packet_desc);
            for (int i = 0; i < NUM_FB_URBS; i++) {
                struct usbdevfs_urb *u = (struct usbdevfs_urb *)calloc(1, fbsz);
                uint8_t *b = (uint8_t *)calloc(1, 8);
                if (!u || !b) {
                    free(u);
                    free(b);
                    free_stream_resources(ctx);
                    return -ENOMEM;
                }
                u->type = USBDEVFS_URB_TYPE_ISO;
                u->endpoint = (unsigned char)(ctx->ep_fb | 0x80);
                u->buffer = b;
                u->buffer_length = is_high_speed ? 4 : 3;
                u->number_of_packets = 1;
                u->usercontext = &ctx->fb_urbs[i];
                ctx->fb_urbs[i].urb = u;
                ctx->fb_urbs[i].buf = b;
                ctx->fb_urbs[i].submitted = 0;
                ctx->fb_urbs[i].is_feedback = 1;
            }
        }
        atomic_store_explicit(&ctx->device_lost, 0, memory_order_release);
        atomic_store_explicit(&ctx->running, 1, memory_order_release);
        atomic_store_explicit(&ctx->init_status, 0, memory_order_release);
        if (pthread_create(&ctx->thread, NULL, uac_io_thread, ctx) != 0) {
            atomic_store_explicit(&ctx->running, 0, memory_order_release);
            free_stream_resources(ctx);
            return -EAGAIN;
        }
        ctx->thread_started = 1;
        for (int w = 0; w < 60; w++) {
            int st = atomic_load_explicit(&ctx->init_status, memory_order_acquire);
            if (st > 0) return 0;
            if (st < 0) {
                stop_internal(ctx);
                return st;
            }
            usleep(1000);
        }
        return 0;
    }
    return start_rc;
}

JNIEXPORT jint JNICALL
Java_com_sonance_player_playback_uac_UacNative_nativeSetInterface(
        JNIEnv *env, jclass clazz, jint fd, jint iface_num, jint alt_setting) {
    (void)env;
    (void)clazz;
    if (fd < 0) return -EINVAL;
    struct usbdevfs_setinterface si;
    si.interface = (unsigned int)iface_num;
    si.altsetting = (unsigned int)alt_setting;
    int rc = ioctl(fd, USBDEVFS_SETINTERFACE, &si);
    if (rc < 0) {
        int err = -errno;
        LOGE("USBDEVFS_SETINTERFACE iface=%d alt=%d failed: %d", iface_num, alt_setting, err);
        return err;
    }
    LOGI("USBDEVFS_SETINTERFACE iface=%d alt=%d OK", iface_num, alt_setting);
    return 0;
}

static inline int32_t read_sample_s32(const uint8_t *p, int src_enc) {
    switch (src_enc) {
        case SRC_ENC_PCM_16: {
            int16_t s = (int16_t)((uint16_t)p[0] | ((uint16_t)p[1] << 8));
            return ((int32_t)s) << 16;
        }
        case SRC_ENC_PCM_24: {
            uint32_t u = ((uint32_t)p[0] << 8) | ((uint32_t)p[1] << 16) | ((uint32_t)p[2] << 24);
            return (int32_t)u;
        }
        case SRC_ENC_PCM_32: {
            uint32_t u = (uint32_t)p[0] | ((uint32_t)p[1] << 8) |
                         ((uint32_t)p[2] << 16) | ((uint32_t)p[3] << 24);
            return (int32_t)u;
        }
        case SRC_ENC_PCM_FLOAT: {
            float f;
            memcpy(&f, p, sizeof(f));
            if (f > 1.0f) f = 1.0f;
            else if (f < -1.0f) f = -1.0f;
            double d = (double)f * 2147483647.0;
            return (int32_t)d;
        }
        default:
            return 0;
    }
}

static inline void write_sample_wire(uint8_t *dst, int32_t s32, int slot_bytes) {
    if (slot_bytes == 2) {
        int16_t s16 = (int16_t)(s32 >> 16);
        dst[0] = (uint8_t)(s16 & 0xFF);
        dst[1] = (uint8_t)((s16 >> 8) & 0xFF);
    } else if (slot_bytes == 3) {
        uint32_t u = (uint32_t)s32;
        dst[0] = (uint8_t)((u >> 8) & 0xFF);
        dst[1] = (uint8_t)((u >> 16) & 0xFF);
        dst[2] = (uint8_t)((u >> 24) & 0xFF);
    } else {
        uint32_t u = (uint32_t)s32;
        dst[0] = (uint8_t)(u & 0xFF);
        dst[1] = (uint8_t)((u >> 8) & 0xFF);
        dst[2] = (uint8_t)((u >> 16) & 0xFF);
        dst[3] = (uint8_t)((u >> 24) & 0xFF);
    }
}

JNIEXPORT jint JNICALL
Java_com_sonance_player_playback_uac_UacNative_nativeWrite(
        JNIEnv *env, jclass clazz, jlong handle,
        jobject direct_buf, jint offset, jint length, jint src_enc) {
    (void)clazz;
    UacContext *ctx = (UacContext *)(uintptr_t)handle;
    if (!ctx || !ctx->ring || !atomic_load_explicit(&ctx->running, memory_order_acquire)) {
        return -1;
    }
    if (!direct_buf || length <= 0) return 0;

    uint8_t *base = (uint8_t *)(*env)->GetDirectBufferAddress(env, direct_buf);
    if (!base) return -2;

    int src_bps = (src_enc == SRC_ENC_PCM_16) ? 2 : (src_enc == SRC_ENC_PCM_24) ? 3 : 4;
    int src_frame_bytes = src_bps * ctx->channels;
    if (src_frame_bytes <= 0) return 0;

    int req_frames = length / src_frame_bytes;
    if (req_frames <= 0) return 0;

    uint64_t wpos = atomic_load_explicit(&ctx->write_pos, memory_order_relaxed);
    uint64_t rpos = atomic_load_explicit(&ctx->read_pos, memory_order_acquire);
    uint64_t used = (wpos >= rpos) ? (wpos - rpos) : 0;
    uint64_t free_frames = (used < ctx->ring_frames) ? (ctx->ring_frames - used - 1) : 0;
    if (free_frames == 0) return 0;

    int to_write = ((uint64_t)req_frames < free_frames) ? req_frames : (int)free_frames;
    const uint8_t *src = base + offset;
    float gain = load_gain(ctx);
    int fast_copy = (gain >= 0.9999f && src_enc != SRC_ENC_PCM_FLOAT && src_bps == ctx->slot_bytes);

    if (fast_copy) {
        /* 100% bit-exact zero-conversion copy */
        int remaining = to_write;
        uint64_t wp = wpos;
        const uint8_t *sp = src;
        while (remaining > 0) {
            uint32_t idx = (uint32_t)(wp & ctx->ring_mask);
            uint32_t contig = ctx->ring_frames - idx;
            int chunk = (remaining < (int)contig) ? remaining : (int)contig;
            size_t bytes = (size_t)chunk * (size_t)ctx->frame_bytes;
            memcpy(ctx->ring + (size_t)idx * ctx->frame_bytes, sp, bytes);
            sp += bytes;
            wp += (uint64_t)chunk;
            remaining -= chunk;
        }
    } else {
        int apply_gain = (gain < 0.9999f);
        double dg = (double)gain;
        for (int f = 0; f < to_write; f++) {
            uint32_t idx = (uint32_t)((wpos + (uint64_t)f) & ctx->ring_mask);
            uint8_t *dst_f = ctx->ring + (size_t)idx * ctx->frame_bytes;
            const uint8_t *src_f = src + (size_t)f * src_frame_bytes;
            for (int c = 0; c < ctx->channels; c++) {
                int32_t s32 = read_sample_s32(src_f + c * src_bps, src_enc);
                if (apply_gain) {
                    int64_t v = (int64_t)((double)s32 * dg);
                    if (v > 2147483647LL) v = 2147483647LL;
                    else if (v < -2147483648LL) v = -2147483648LL;
                    s32 = (int32_t)v;
                }
                write_sample_wire(dst_f + c * ctx->slot_bytes, s32, ctx->slot_bytes);
            }
        }
    }

    atomic_store_explicit(&ctx->write_pos, wpos + (uint64_t)to_write, memory_order_release);
    return to_write * src_frame_bytes;
}

JNIEXPORT void JNICALL
Java_com_sonance_player_playback_uac_UacNative_nativePause(JNIEnv *env, jclass clazz, jlong handle, jboolean paused) {
    (void)env;
    (void)clazz;
    UacContext *ctx = (UacContext *)(uintptr_t)handle;
    if (!ctx) return;
    atomic_store_explicit(&ctx->paused, paused ? 1 : 0, memory_order_release);
}

JNIEXPORT void JNICALL
Java_com_sonance_player_playback_uac_UacNative_nativeFlush(JNIEnv *env, jclass clazz, jlong handle) {
    (void)env;
    (void)clazz;
    UacContext *ctx = (UacContext *)(uintptr_t)handle;
    if (!ctx) return;
    uint64_t rpos = atomic_load_explicit(&ctx->read_pos, memory_order_acquire);
    atomic_store_explicit(&ctx->write_pos, rpos, memory_order_release);
    atomic_store_explicit(&ctx->frames_played, 0, memory_order_release);
    atomic_store_explicit(&ctx->prebuffering, 1, memory_order_relaxed);
    ctx->fade_env = 0.0f;
}

JNIEXPORT void JNICALL
Java_com_sonance_player_playback_uac_UacNative_nativeSetSoftwareGain(JNIEnv *env, jclass clazz, jlong handle, jfloat gain) {
    (void)env;
    (void)clazz;
    UacContext *ctx = (UacContext *)(uintptr_t)handle;
    if (!ctx) return;
    if (gain < 0.0f) gain = 0.0f;
    if (gain > 1.0f) gain = 1.0f;
    store_gain(ctx, gain);
}

JNIEXPORT jlong JNICALL
Java_com_sonance_player_playback_uac_UacNative_nativeGetFramesPlayed(JNIEnv *env, jclass clazz, jlong handle) {
    (void)env;
    (void)clazz;
    UacContext *ctx = (UacContext *)(uintptr_t)handle;
    if (!ctx) return 0;
    return (jlong)atomic_load_explicit(&ctx->frames_played, memory_order_relaxed);
}

JNIEXPORT jint JNICALL
Java_com_sonance_player_playback_uac_UacNative_nativeGetBufferedFrames(JNIEnv *env, jclass clazz, jlong handle) {
    (void)env;
    (void)clazz;
    UacContext *ctx = (UacContext *)(uintptr_t)handle;
    if (!ctx) return 0;
    uint64_t wpos = atomic_load_explicit(&ctx->write_pos, memory_order_acquire);
    uint64_t rpos = atomic_load_explicit(&ctx->read_pos, memory_order_acquire);
    return (wpos >= rpos) ? (jint)(wpos - rpos) : 0;
}

JNIEXPORT jboolean JNICALL
Java_com_sonance_player_playback_uac_UacNative_nativeIsRunning(JNIEnv *env, jclass clazz, jlong handle) {
    (void)env;
    (void)clazz;
    UacContext *ctx = (UacContext *)(uintptr_t)handle;
    if (!ctx) return JNI_FALSE;
    return atomic_load_explicit(&ctx->running, memory_order_acquire) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_sonance_player_playback_uac_UacNative_nativeIsDeviceLost(JNIEnv *env, jclass clazz, jlong handle) {
    (void)env;
    (void)clazz;
    UacContext *ctx = (UacContext *)(uintptr_t)handle;
    if (!ctx) return JNI_FALSE;
    return atomic_load_explicit(&ctx->device_lost, memory_order_acquire) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_com_sonance_player_playback_uac_UacNative_nativeGetIoThreadId(JNIEnv *env, jclass clazz, jlong handle) {
    (void)env;
    (void)clazz;
    UacContext *ctx = (UacContext *)(uintptr_t)handle;
    if (!ctx) return 0;
    return (jint)atomic_load_explicit(&ctx->io_tid, memory_order_acquire);
}

JNIEXPORT void JNICALL
Java_com_sonance_player_playback_uac_UacNative_nativeStop(JNIEnv *env, jclass clazz, jlong handle) {
    (void)env;
    (void)clazz;
    stop_internal((UacContext *)(uintptr_t)handle);
}

JNIEXPORT void JNICALL
Java_com_sonance_player_playback_uac_UacNative_nativeDestroy(JNIEnv *env, jclass clazz, jlong handle) {
    (void)env;
    (void)clazz;
    UacContext *ctx = (UacContext *)(uintptr_t)handle;
    if (!ctx) return;
    stop_internal(ctx);
    free(ctx);
}
