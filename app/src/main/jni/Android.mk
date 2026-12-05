LOCAL_PATH := $(call my-dir)

include $(CLEAR_VARS)
LOCAL_MODULE := sonance_uac
LOCAL_SRC_FILES := sonance_uac.c
LOCAL_CFLAGS := -std=c11 -Os -fvisibility=hidden -ffunction-sections -fdata-sections -Wall -Wextra
LOCAL_LDFLAGS := -Wl,--gc-sections
ifeq ($(TARGET_ARCH_ABI),arm64-v8a)
    LOCAL_LDFLAGS += -Wl,-z,max-page-size=16384
endif
LOCAL_LDLIBS := -llog
include $(BUILD_SHARED_LIBRARY)
