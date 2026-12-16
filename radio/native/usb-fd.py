"""Adapt the pinned librtlsdr snapshot to an Android USB Host descriptor."""
from pathlib import Path
import sys
src, dst = map(Path, sys.argv[1:])
code = src.read_text()
# The FC2580 file in the pinned snapshot does not identify a file-level license.
# Keep the enum slot, but exclude the tuner implementation from the APK.
code = code.replace('#include "tuner_fc2580.h"\n', '')
start = code.index('int fc2580_init(')
end = code.index('int r820t_init(', start)
code = code[:start] + code[end:]
start = code.index('\t{\n\t\tfc2580_init,')
end = code.index('\n\t},', start) + len('\n\t},')
code = code[:start] + '\t{ NULL, NULL, NULL, NULL, NULL, NULL, NULL },' + code[end:]
start = code.index('\treg = rtlsdr_i2c_read_reg(dev, FC2580_I2C_ADDR')
end = code.index('\treg = rtlsdr_i2c_read_reg(dev, FC0012_I2C_ADDR', start)
code = code[:start] + code[end:]

begin = code.index('int rtlsdr_open(rtlsdr_dev_t **out_dev, uint32_t index)')
end = code.index('\nint rtlsdr_close(', begin)
original = code[begin:end]
start_init = original.index('\tdev->rtl_xtal =')
fd_open = """int rtlsdr_open_fd(rtlsdr_dev_t **out_dev, int fd)
{
    int r;
    uint8_t reg;
    rtlsdr_dev_t *dev = calloc(1, sizeof(*dev));
    if (!dev) return -ENOMEM;

    const struct libusb_init_option options[] = {
        { .option = LIBUSB_OPTION_NO_DEVICE_DISCOVERY, .value.ival = 1 }
    };
    r = libusb_init_context(&dev->ctx, options, 1);
    if (r < 0) { free(dev); return r; }

    memcpy(dev->fir, fir_default, sizeof(fir_default));
    dev->dev_lost = 1;
    r = libusb_wrap_sys_device(dev->ctx, fd, &dev->devh);
    if (r < 0) goto err;

    r = libusb_claim_interface(dev->devh, 0);
    if (r < 0) goto err;

"""
fd_open += original[start_init:]
fd_open = fd_open.replace('libusb_reset_device(dev->devh);', 'r = LIBUSB_ERROR_IO;\n\t\tgoto err;')
fd_open = fd_open.replace(
    'if (dev->tuner->init)\n\t\tr = dev->tuner->init(dev);',
    'if (dev->tuner->init && (r = dev->tuner->init(dev)) < 0) goto err;',
)
code = code[:end] + '\n' + fd_open + code[end:]
code = code.replace('buf, len, n_read, BULK_TIMEOUT);', 'buf, len, n_read, 300);')
dst.write_text(code)
