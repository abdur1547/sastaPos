import { TestBed } from "@angular/core/testing";

import { ReceiptLayout } from "../../../../core/hardware/receipt.gateway";
import { ReceiptPaperComponent } from "./receipt-paper.component";

describe("ReceiptPaperComponent", () => {
  async function render(layout: ReceiptLayout): Promise<HTMLElement> {
    const fixture = TestBed.createComponent(ReceiptPaperComponent);
    fixture.componentRef.setInput("layout", layout);
    await fixture.whenStable();
    return fixture.nativeElement;
  }

  const lines = [
    "Store",
    "TOTAL  PKR 118.00",
    "FBR Invoice No:",
    "7000007DI1",
    "Thanks",
  ];

  it("shows the Rust lines verbatim when there is no FBR image", async () => {
    const element = await render({
      version: 1,
      paperWidthMm: 58,
      columns: 32,
      lines,
    });
    expect(element.querySelectorAll("pre")).toHaveLength(1);
    expect(element.querySelector("pre")?.textContent).toBe(lines.join("\n"));
    expect(element.querySelector("img")).toBeNull();
  });

  it("puts the FBR logo and QR code where the printer prints them", async () => {
    const element = await render({
      version: 1,
      paperWidthMm: 80,
      columns: 48,
      lines,
      image: {
        beforeLine: 4,
        widthDots: 576,
        heightDots: 264,
        dataUrl: "data:image/bmp;base64,Qk0=",
      },
    });
    const [before, after] = Array.from(element.querySelectorAll("pre"));
    expect(before.textContent).toBe(lines.slice(0, 4).join("\n"));
    expect(after.textContent).toBe("Thanks");
    const image = element.querySelector("img");
    expect(image?.getAttribute("src")).toBe("data:image/bmp;base64,Qk0=");
    expect(image?.getAttribute("alt")).toContain("QR code");
  });
});
