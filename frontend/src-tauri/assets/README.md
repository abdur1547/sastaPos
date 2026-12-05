# Receipt assets

## fbr-di-logo-176.bin

The FBR Digital Invoicing System logo printed beside the invoice QR code on receipts of sales
FBR has accepted (DI API v1.12, section 6). It is embedded in the app by `src/receipt.rs`.

- Source: the logo image in FBR's "Technical Specifications for DI API" v1.12 PDF.
- Format: 176 x 176 dots, 1 bit per dot, rows of 22 bytes, most significant bit first,
  1 = black. 176 dots is about 0.87 inch at a thermal printer's 203 dpi.
- Made by resizing the source to 176 x 176 (Lanczos), converting to greyscale and
  thresholding at 160 (darker = black).

To regenerate it from a new source image:

```python
from PIL import Image
img = Image.open("fbr-logo.png").convert("L").resize((176, 176), Image.LANCZOS)
bw = img.point(lambda v: 0 if v < 160 else 255, "1")
px = bw.load()
data = bytearray()
for y in range(176):
    for xb in range(0, 176, 8):
        b = 0
        for bit in range(8):
            if px[xb + bit, y] == 0:
                b |= 0x80 >> bit
        data.append(b)
open("fbr-di-logo-176.bin", "wb").write(bytes(data))
```
