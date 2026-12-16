#!/bin/sh
set -eu
native=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
usb="$1/libusb"
rtl="$1/rtl-sdr"
sysroot="$2"
arch=${3:-arm64-v8a}
case "$arch" in
  arm64-v8a) triplet=aarch64-linux-android ;;
  x86_64) triplet=x86_64-linux-android ;;
  *) exit 2 ;;
esac
out="$native/../src/main/jniLibs/$arch"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
mkdir -p "$out"
python3 "$native/usb-fd.py" "$rtl/src/librtlsdr.c" "$tmp/librtlsdr.c"
cc=${CC:-clang}
if [ -z "${BUILTINS:-}" ]; then
    BUILTINS=$("$cc" "--target=${triplet}28" --print-libgcc-file-name)
fi
test -f "$BUILTINS"
compile() {
    "$cc" "--target=${triplet}28" "--sysroot=$sysroot" -fuse-ld=lld \
        -O2 -fPIC -shared -nodefaultlibs -Wl,--no-undefined -Wl,-z,max-page-size=16384 "$@" ${BUILTINS:+"$BUILTINS"} -lc -ldl -lm
}
compile -I"$usb/android" -I"$usb/libusb" -I"$usb/libusb/os" -D_GNU_SOURCE \
    "$usb/libusb/core.c" "$usb/libusb/descriptor.c" "$usb/libusb/hotplug.c" "$usb/libusb/io.c" \
    "$usb/libusb/strerror.c" "$usb/libusb/sync.c" "$usb/libusb/os/events_posix.c" \
    "$usb/libusb/os/threads_posix.c" "$usb/libusb/os/linux_usbfs.c" "$usb/libusb/os/linux_netlink.c" \
    -Wl,-soname,libondara_usb.so -llog -o "$out/libondara_usb.so"
compile -I"$rtl/include" -I"$usb/libusb" -D_GNU_SOURCE \
    "$tmp/librtlsdr.c" "$rtl/src/tuner_e4k.c" "$rtl/src/tuner_fc0012.c" "$rtl/src/tuner_fc0013.c" \
    "$rtl/src/tuner_r82xx.c" "$native/bridge.c" \
    -L"$out" -Wl,-soname,libondara_rtl.so -londara_usb -o "$out/libondara_rtl.so"
