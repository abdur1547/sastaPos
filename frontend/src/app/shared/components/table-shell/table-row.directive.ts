import {
  Directive,
  HostBinding,
  HostListener,
  input,
  output,
} from "@angular/core";

@Directive({
  selector: "tr[appTableRow]",
})
export class AppTableRowDirective {
  readonly selectable = input(true);
  readonly ariaLabel = input<string | null>(null);
  readonly rowAction = output<void>();

  @HostBinding("style.cursor")
  get cursorStyle(): string | null {
    return this.selectable() ? "pointer" : "default";
  }

  @HostBinding("attr.tabindex")
  get tabIndexAttr(): number | null {
    return this.selectable() ? 0 : null;
  }

  @HostBinding("attr.role")
  get roleAttr(): string | null {
    return this.selectable() ? "link" : null;
  }

  @HostBinding("attr.aria-label")
  get ariaLabelAttr(): string | null {
    return this.selectable() ? this.ariaLabel() : null;
  }

  @HostListener("click")
  onClick(): void {
    if (this.selectable()) {
      this.rowAction.emit();
    }
  }

  @HostListener("keydown.enter", ["$event"])
  onEnter(event: Event): void {
    if (this.selectable()) {
      event.preventDefault();
      this.rowAction.emit();
    }
  }

  @HostListener("keydown.space", ["$event"])
  onSpace(event: Event): void {
    if (this.selectable()) {
      event.preventDefault();
      this.rowAction.emit();
    }
  }
}
