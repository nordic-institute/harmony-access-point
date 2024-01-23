import { Component, OnInit } from '@angular/core';
import { MatLegacyDialogRef as MatDialogRef } from "@angular/material/legacy-dialog";

@Component({
  selector: 'app-errorlog-details',
  templateUrl: './errorlog-details.component.html',
  styleUrls: ['./errorlog-details.component.css']
})
export class ErrorlogDetailsComponent {

  message;

  constructor(public dialogRef: MatDialogRef<ErrorlogDetailsComponent>) { }

}
