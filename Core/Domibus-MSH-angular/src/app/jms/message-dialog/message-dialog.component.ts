import {ChangeDetectorRef, Component, OnInit} from '@angular/core';
import { MatLegacyDialogRef as MatDialogRef } from '@angular/material/legacy-dialog';

@Component({
  selector: 'app-message-dialog',
  templateUrl: './message-dialog.component.html',
  styleUrls: ['./message-dialog.component.css']
})
export class MessageDialogComponent {

  message: any;
  currentSearchSelectedSource: any;

  constructor(public dialogRef: MatDialogRef<MessageDialogComponent>, private changeDetector: ChangeDetectorRef) {
  }

  ngAfterViewChecked() {
    this.changeDetector.detectChanges();
  }

}
