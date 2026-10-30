import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { MatButtonModule } from '@angular/material/button';
import {
  MAT_DIALOG_DATA,
  MatDialogModule,
  MatDialogRef,
} from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';

import { StockMovementItem } from '../../models/inventory.model';

@Component({
  selector: 'app-stock-movement-detail-dialog',
  imports: [CommonModule, MatDialogModule, MatButtonModule, MatIconModule],
  templateUrl: './stock-movement-detail-dialog.component.html',
  styleUrl: './stock-movement-detail-dialog.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class StockMovementDetailDialogComponent {
  private readonly dialogRef = inject(MatDialogRef<StockMovementDetailDialogComponent>);
  protected readonly movement = inject<StockMovementItem>(MAT_DIALOG_DATA);

  protected close(): void {
    this.dialogRef.close();
  }
}

