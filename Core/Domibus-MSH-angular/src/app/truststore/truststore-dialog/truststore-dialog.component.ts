import {Component, Inject} from '@angular/core';
import {TrustStoreEntry} from '../support/trustore.model';
import {MAT_DIALOG_DATA, MatDialogRef} from '@angular/material/dialog';

/**
 * @Author Dussart Thomas
 * @Since 3.3
 */

@Component({
  selector: 'app-truststore-dialog',
  templateUrl: './truststore-dialog.component.html',
  styleUrls: ['./truststore-dialog.component.css']
})
export class TruststoreDialogComponent {
  title: string;
  trustStoreEntry: TrustStoreEntry;

  constructor(public dialogRef: MatDialogRef<TruststoreDialogComponent>, @Inject(MAT_DIALOG_DATA) public data: any) {
    this.trustStoreEntry = data.trustStoreEntry;
    this.title = data.title;
  }

}
