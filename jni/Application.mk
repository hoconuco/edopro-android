APP_ABI := armeabi-v7a arm64-v8a x86 #x86_64
APP_PLATFORM := android-16
APP_STL := c++_static
APP_CPPFLAGS := -std=c++1z -fno-rtti -fexceptions
APP_CFLAGS := -fPIC -pipe -fno-stack-protector
APP_OPTIM := release
# 16 KB page-size support for every native library (Android 15+ devices with 16 KB pages).
# A single 4 KB-aligned library puts the whole app in "page size compat" mode, where the
# WindBot Mono runtime aborts at startup.
APP_LDFLAGS += -Wl,-z,max-page-size=16384 -Wl,-z,common-page-size=16384
