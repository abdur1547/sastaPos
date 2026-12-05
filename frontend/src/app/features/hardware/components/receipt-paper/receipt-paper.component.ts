import {
  ChangeDetectionStrategy,
  Component,
  computed,
  input,
} from "@angular/core";

import { ReceiptLayout } from "../../../../core/hardware/receipt.gateway";

/** Rust-generated receipt text, with the FBR logo and QR code where the printer puts them. */
@Component({
  selector: "app-receipt-paper",
  template: `
    <pre
      class="m-0 box-content whitespace-pre bg-white p-4 font-mono text-sm leading-5 text-slate-900"
      [class.pb-0]="layout().image"
      [style.width.ch]="layout().columns"
      [textContent]="before()"
    ></pre>
    @if (layout().image; as image) {
      <img
        class="block box-content bg-white px-4 py-1 [image-rendering:pixelated]"
        [style.width.ch]="layout().columns"
        [src]="image.dataUrl"
        [attr.width]="image.widthDots"
        [attr.height]="image.heightDots"
        alt="FBR Digital Invoicing logo and invoice QR code"
      />
      <pre
        class="m-0 box-content whitespace-pre bg-white p-4 pt-0 font-mono text-sm leading-5 text-slate-900"
        [style.width.ch]="layout().columns"
        [textContent]="after()"
      ></pre>
    }
  `,

  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ReceiptPaperComponent {
  readonly layout = input.required<ReceiptLayout>();

  private readonly split = computed(() => {
    const { lines, image } = this.layout();
    return image ? image.beforeLine : lines.length;
  });
  protected readonly before = computed(() =>
    this.layout().lines.slice(0, this.split()).join("\n"),
  );
  protected readonly after = computed(() =>
    this.layout().lines.slice(this.split()).join("\n"),
  );
}
