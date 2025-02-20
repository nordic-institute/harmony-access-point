import {Component, ElementRef, Inject, OnInit, ViewChild} from '@angular/core';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import {SecurityService} from '../../security/security.service';
import {EditPluginUserFormBaseComponent} from './edit-plugin-user-form-base.component';
import {HttpHeaders} from "@angular/common/http";
import {Observable} from "rxjs/Observable";
import {PasswordPolicyRO} from "../../security/passwordPolicyRO";

@Component({
  selector: 'editbasicpluginuser-form',
  templateUrl: './edit-basic-plugin-user-form.component.html',
  styleUrls: ['./edit-plugin-user.component.css']
})

export class EditBasicPluginUserFormComponent extends EditPluginUserFormBaseComponent implements OnInit {

  passwordConfirmation: string;
  public passwordPattern: string;
  public passwordValidationMessage: string;
  data$: Promise<PasswordPolicyRO>;

  @ViewChild('user_name') user_name: ElementRef;

  constructor(public dialogRef: MatDialogRef<EditBasicPluginUserFormComponent>,
              @Inject(MAT_DIALOG_DATA) public data: any,
              private securityService: SecurityService) {

    super(dialogRef, data);

    this.passwordConfirmation = data.user.password;
  }


  async ngOnInit() {
  /*  const headers = new HttpHeaders({
      'Cache-Control': 'no-cache, no-store, must-revalidate',
      'Pragma': 'no-cache',
      'Expires': '0'
    });*/

    const passwordPolicy = await this.securityService.getPluginPasswordPolicy();
    this.passwordPattern = passwordPolicy.pattern;
    this.passwordValidationMessage = passwordPolicy.validationMessage;
    this.loadData();

    window.setTimeout(() => this.user_name.nativeElement.focus(), 1000);
  }

  loadData() {
    this.data$ = this.securityService.getPluginPasswordPolicy()
  }

}
