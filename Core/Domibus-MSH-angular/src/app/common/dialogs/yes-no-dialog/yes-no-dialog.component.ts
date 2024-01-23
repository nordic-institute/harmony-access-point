import {Component, Inject, OnInit} from '@angular/core';
import { MAT_LEGACY_DIALOG_DATA as MAT_DIALOG_DATA, MatLegacyDialogRef as MatDialogRef } from '@angular/material/legacy-dialog';
import {YesNoDialogData} from '../DialogData';

@Component({
  selector: 'yes-no-dialog',
  templateUrl: './yes-no-dialog.component.html',
  styleUrls: ['./yes-no-dialog.component.css']
})
export class YesNoDialogComponent {

  constructor(@Inject(MAT_DIALOG_DATA) public data: YesNoDialogData,
              public dialogRef: MatDialogRef<YesNoDialogComponent>) {
  }

}
