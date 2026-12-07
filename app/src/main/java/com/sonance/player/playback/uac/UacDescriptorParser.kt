package com.sonance.player.playback.uac

/**
 * 标准 USB Audio Class 1.0 / 2.0 原始配置描述符解析器（纯 Kotlin，可直接在 JVM 单元测试）。
 *
 * 从 `UsbDeviceConnection.rawDescriptors` 中解析出：
 * - AudioControl 接口号、UAC 版本（UAC 1.0 vs UAC 2.0）
 * - UAC 2.0 Clock Source ID（用于查询和切换硬件采样率）
 * - Feature Unit ID（用于解除静音和调节硬件 DAC 音量）
 * - 所有 PCM 输出 AudioStreaming AltSetting（位深、子槽字节数、声道数、ISO OUT 端点、最大包长、异步 Feedback 端点）
 */
data class UacAltSetting(
    val interfaceNumber: Int,
    val alternateSetting: Int,
    val channels: Int,
    val slotBytes: Int,
    val bitResolution: Int,
    val epOutAddress: Int,
    val maxPacketSize: Int,
    val bInterval: Int,
    val syncType: Int,            // 1 = Async, 2 = Adaptive, 3 = Sync
    val epFeedbackAddress: Int,   // 0 if none
    val discreteRates: List<Int>  // populated for UAC 1.0; empty for UAC 2.0 (queried via Clock Source RANGE)
)

data class UacDeviceDescriptor(
    val isUac2: Boolean,
    val acInterfaceNumber: Int,
    val clockSourceId: Int,
    val featureUnitId: Int,
    val allFeatureUnitIds: List<Int> = if (featureUnitId > 0) listOf(featureUnitId) else emptyList(),
    val altSettings: List<UacAltSetting>
)

object UacDescriptorParser {

    private const val DESC_INTERFACE = 0x04
    private const val DESC_ENDPOINT = 0x05
    private const val DESC_CS_INTERFACE = 0x24

    private const val USB_CLASS_AUDIO = 0x01
    private const val SUBCLASS_AUDIOCONTROL = 0x01
    private const val SUBCLASS_AUDIOSTREAMING = 0x02

    private const val UAC_PROTOCOL_V2 = 0x20

    private const val AC_OUTPUT_TERMINAL = 0x03
    private const val AC_MIXER_UNIT = 0x04
    private const val AC_SELECTOR_UNIT = 0x05
    private const val AC_FEATURE_UNIT = 0x06
    private const val AC_CLOCK_SOURCE = 0x0A

    private const val TERM_USB_STREAMING = 0x0101
    private const val TERM_SPEAKER = 0x0301
    private const val TERM_HEADPHONES = 0x0302
    private const val TERM_HEADSET = 0x0402

    private const val AS_GENERAL = 0x01
    private const val AS_FORMAT_TYPE = 0x02

    fun parse(raw: ByteArray): UacDeviceDescriptor? {
        if (raw.size < 9) return null

        var acInterfaceNumber = -1
        var isUac2 = false
        var clockSourceId = 0
        var featureUnitId = 0
        val allFeatureUnitIds = mutableListOf<Int>()
        val outputTerminals = mutableListOf<Pair<Int, Int>>() // (terminalId, wTerminalType)
        val unitSources = mutableMapOf<Int, List<Int>>()

        var curClass = -1
        var curSubClass = -1
        var curIfaceNum = -1
        var curAltSetting = 0

        val altSettings = mutableListOf<UacAltSetting>()

        // Active AudioStreaming alt setting builder
        var inAsAlt = false
        var isPcm = false
        var channels = 2
        var slotBytes = 0
        var bitRes = 0
        var epOut = 0
        var maxPkt = 0
        var bInterval = 1
        var syncType = 0
        var epFeedback = 0
        val discreteRates = mutableListOf<Int>()

        fun flushAsAlt() {
            if (inAsAlt && isPcm && epOut != 0 && channels in 1..2 && slotBytes in 2..4 && maxPkt > 0) {
                altSettings += UacAltSetting(
                    interfaceNumber = curIfaceNum,
                    alternateSetting = curAltSetting,
                    channels = channels,
                    slotBytes = slotBytes,
                    bitResolution = if (bitRes > 0) bitRes else slotBytes * 8,
                    epOutAddress = epOut,
                    maxPacketSize = maxPkt,
                    bInterval = bInterval.coerceIn(1, 16),
                    syncType = syncType,
                    epFeedbackAddress = epFeedback,
                    discreteRates = discreteRates.toList()
                )
            }
            inAsAlt = false
            isPcm = false
            channels = 2
            slotBytes = 0
            bitRes = 0
            epOut = 0
            maxPkt = 0
            bInterval = 1
            syncType = 0
            epFeedback = 0
            discreteRates.clear()
        }

        var pos = 0
        while (pos + 2 <= raw.size) {
            val len = raw[pos].toInt() and 0xFF
            if (len < 2 || pos + len > raw.size) break
            val type = raw[pos + 1].toInt() and 0xFF

            when (type) {
                DESC_INTERFACE -> {
                    flushAsAlt()
                    if (len >= 9) {
                        curIfaceNum = raw[pos + 2].toInt() and 0xFF
                        curAltSetting = raw[pos + 3].toInt() and 0xFF
                        curClass = raw[pos + 5].toInt() and 0xFF
                        curSubClass = raw[pos + 6].toInt() and 0xFF
                        val proto = raw[pos + 7].toInt() and 0xFF
                        if (curClass == USB_CLASS_AUDIO && curSubClass == SUBCLASS_AUDIOCONTROL) {
                            acInterfaceNumber = curIfaceNum
                            isUac2 = (proto == UAC_PROTOCOL_V2)
                        } else if (curClass == USB_CLASS_AUDIO && curSubClass == SUBCLASS_AUDIOSTREAMING && curAltSetting > 0) {
                            inAsAlt = true
                        }
                    }
                }

                DESC_CS_INTERFACE -> {
                    if (len >= 4) {
                        val subType = raw[pos + 2].toInt() and 0xFF
                        if (curClass == USB_CLASS_AUDIO && curSubClass == SUBCLASS_AUDIOCONTROL) {
                            if (isUac2 && subType == AC_CLOCK_SOURCE && clockSourceId == 0) {
                                clockSourceId = raw[pos + 3].toInt() and 0xFF
                            } else if (subType == AC_OUTPUT_TERMINAL && len >= 8) {
                                val id = raw[pos + 3].toInt() and 0xFF
                                val termType = le16(raw, pos + 4)
                                val srcId = raw[pos + 7].toInt() and 0xFF
                                if (id > 0) {
                                    outputTerminals += id to termType
                                    if (srcId > 0) unitSources[id] = listOf(srcId)
                                }
                            } else if ((subType == AC_MIXER_UNIT || subType == AC_SELECTOR_UNIT) && len >= 5) {
                                val id = raw[pos + 3].toInt() and 0xFF
                                val nrInPins = raw[pos + 4].toInt() and 0xFF
                                if (id > 0 && nrInPins > 0) {
                                    val srcs = mutableListOf<Int>()
                                    for (i in 0 until nrInPins) {
                                        val sPos = pos + 5 + i
                                        if (sPos < pos + len) {
                                            val s = raw[sPos].toInt() and 0xFF
                                            if (s > 0) srcs += s
                                        }
                                    }
                                    if (srcs.isNotEmpty()) unitSources[id] = srcs
                                }
                            } else if (subType == AC_FEATURE_UNIT && len >= 5) {
                                val id = raw[pos + 3].toInt() and 0xFF
                                val srcId = raw[pos + 4].toInt() and 0xFF
                                if (id > 0) {
                                    if (id !in allFeatureUnitIds) allFeatureUnitIds += id
                                    if (srcId > 0) unitSources[id] = listOf(srcId)
                                }
                            }
                        } else if (inAsAlt) {
                            if (subType == AS_GENERAL) {
                                if (isUac2 && len >= 11) {
                                    val fmtType = raw[pos + 5].toInt() and 0xFF
                                    val bmFormats = le32(raw, pos + 6)
                                    isPcm = (fmtType == 1) && ((bmFormats and 0x01) != 0)
                                    channels = raw[pos + 10].toInt() and 0xFF
                                } else if (!isUac2 && len >= 7) {
                                    val fmtTag = le16(raw, pos + 5)
                                    isPcm = (fmtTag == 0x0001)
                                }
                            } else if (subType == AS_FORMAT_TYPE) {
                                val fmtType = raw[pos + 3].toInt() and 0xFF
                                if (fmtType == 1) { // FORMAT_TYPE_I (PCM)
                                    if (isUac2 && len >= 6) {
                                        slotBytes = raw[pos + 4].toInt() and 0xFF
                                        bitRes = raw[pos + 5].toInt() and 0xFF
                                    } else if (!isUac2 && len >= 8) {
                                        channels = raw[pos + 4].toInt() and 0xFF
                                        slotBytes = raw[pos + 5].toInt() and 0xFF
                                        bitRes = raw[pos + 6].toInt() and 0xFF
                                        val samFreqType = raw[pos + 7].toInt() and 0xFF
                                        if (samFreqType == 0 && len >= 14) {
                                            val minR = le24(raw, pos + 8)
                                            val maxR = le24(raw, pos + 11)
                                            for (std in STANDARD_RATES) {
                                                if (std in minR..maxR) discreteRates += std
                                            }
                                        } else if (samFreqType > 0) {
                                            var rPos = pos + 8
                                            repeat(samFreqType) {
                                                if (rPos + 3 <= pos + len) {
                                                    val r = le24(raw, rPos)
                                                    if (r > 0) discreteRates += r
                                                }
                                                rPos += 3
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                DESC_ENDPOINT -> {
                    if (inAsAlt && len >= 7) {
                        val epAddr = raw[pos + 2].toInt() and 0xFF
                        val bmAttr = raw[pos + 3].toInt() and 0xFF
                        val transferType = bmAttr and 0x03
                        if (transferType == 0x01) { // Isochronous
                            val isIn = (epAddr and 0x80) != 0
                            if (!isIn && epOut == 0) {
                                epOut = epAddr
                                val rawMax = le16(raw, pos + 4)
                                val baseSize = rawMax and 0x07FF
                                val mult = 1 + ((rawMax shr 11) and 0x03)
                                maxPkt = baseSize * mult
                                bInterval = raw[pos + 6].toInt() and 0xFF
                                syncType = (bmAttr shr 2) and 0x03
                            } else if (isIn && epOut != 0 && epFeedback == 0) {
                                val usageType = (bmAttr shr 4) and 0x03
                                // Usage type 0x01 = Feedback endpoint (UAC2 / UAC1 async)
                                if (usageType == 0x01 || usageType == 0x00) {
                                    epFeedback = epAddr
                                }
                            }
                        }
                    }
                }
            }
            pos += len
        }
        flushAsAlt()

        if (acInterfaceNumber < 0 || altSettings.isEmpty()) return null

        // 优先从模拟/耳机输出终端（非 USB Streaming 录音终端）沿 bSourceID 回溯定位播放通路的 Feature Unit，
        // 避免带麦小尾巴/耳麦将麦克风输入通路的 Feature Unit 误认成主音量控制单元。
        val outputPathFus = resolveOutputFeatureUnits(outputTerminals, unitSources, allFeatureUnitIds)
        featureUnitId = outputPathFus.firstOrNull() ?: allFeatureUnitIds.firstOrNull() ?: 0
        val orderedFeatureUnits = (outputPathFus + allFeatureUnitIds).distinct()

        return UacDeviceDescriptor(
            isUac2 = isUac2,
            acInterfaceNumber = acInterfaceNumber,
            clockSourceId = clockSourceId,
            featureUnitId = featureUnitId,
            allFeatureUnitIds = orderedFeatureUnits,
            altSettings = altSettings
        )
    }

    private fun resolveOutputFeatureUnits(
        outputTerminals: List<Pair<Int, Int>>,
        unitSources: Map<Int, List<Int>>,
        allFeatureUnitIds: List<Int>
    ): List<Int> {
        if (outputTerminals.isEmpty() || allFeatureUnitIds.isEmpty()) return emptyList()
        val fuSet = allFeatureUnitIds.toSet()
        val playbackTerminals = outputTerminals
            .filter { (_, termType) -> termType != TERM_USB_STREAMING }
            .sortedBy { (_, termType) ->
                when (termType) {
                    TERM_HEADPHONES -> 0
                    TERM_HEADSET -> 1
                    TERM_SPEAKER -> 2
                    else -> 3
                }
            }
        val result = linkedSetOf<Int>()
        for ((termId, _) in playbackTerminals) {
            val queue = ArrayDeque<Int>()
            val visited = hashSetOf<Int>()
            queue.add(termId)
            visited.add(termId)
            while (queue.isNotEmpty()) {
                val cur = queue.removeFirst()
                if (cur in fuSet) {
                    result += cur
                }
                val srcs = unitSources[cur] ?: continue
                for (src in srcs) {
                    if (visited.add(src)) {
                        queue.add(src)
                    }
                }
            }
        }
        return result.toList()
    }

    /**
     * 解析 UAC 2.0 Clock Source `RANGE`（bRequest=0x02, CS_SAM_FREQ_CONTROL）返回的采样率列表。
     * 格式：wNumSubRanges (2B LE) + N * [dMIN (4B LE), dMAX (4B LE), dRES (4B LE)]
     */
    fun parseUac2ClockRanges(buf: ByteArray, length: Int): List<Int> {
        if (length < 2 || buf.size < length) return emptyList()
        val count = le16(buf, 0)
        val rates = linkedSetOf<Int>()
        var off = 2
        repeat(count) {
            if (off + 12 > length) return@repeat
            val minR = le32(buf, off)
            val maxR = le32(buf, off + 4)
            val res = le32(buf, off + 8)
            if (minR > 0 && minR == maxR) {
                rates += minR
            } else if (minR > 0 && maxR >= minR) {
                for (std in STANDARD_RATES) {
                    if (std in minR..maxR) {
                        if (res <= 0 || (std - minR) % res == 0) rates += std
                    }
                }
                if (rates.isEmpty()) rates += minR
            }
            off += 12
        }
        return rates.sorted()
    }

    private fun le16(b: ByteArray, o: Int): Int =
        (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)

    private fun le24(b: ByteArray, o: Int): Int =
        (b[o].toInt() and 0xFF) or
            ((b[o + 1].toInt() and 0xFF) shl 8) or
            ((b[o + 2].toInt() and 0xFF) shl 16)

    private fun le32(b: ByteArray, o: Int): Int =
        (b[o].toInt() and 0xFF) or
            ((b[o + 1].toInt() and 0xFF) shl 8) or
            ((b[o + 2].toInt() and 0xFF) shl 16) or
            ((b[o + 3].toInt() and 0xFF) shl 24)

    val STANDARD_RATES = listOf(
        44_100, 48_000, 88_200, 96_000, 176_400, 192_000, 352_800, 384_000
    )
}
