import {Component, ElementRef, Inject, ViewChild} from '@angular/core';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import {UserValidatorService} from '../../user/support/uservalidator.service';
import {PluginUserService} from '../support/pluginuser.service';
import {EditPluginUserFormBaseComponent} from './edit-plugin-user-form-base.component';

@Component({
  selector: 'editcertificatepluginuser-form',
  templateUrl: './edit-certificate-plugin-user-form.component.html',
  providers: [UserValidatorService, PluginUserService],
  styleUrls: ['./edit-plugin-user.component.css']
})
export class EditCertificatePluginUserFormComponent extends EditPluginUserFormBaseComponent {

  public certificateIdPattern = '';
  public certificateIdMessage = '';

  @ViewChild('certificate_id') certificate_id: ElementRef;

  constructor(public dialogRef: MatDialogRef<EditCertificatePluginUserFormComponent>,
              @Inject(MAT_DIALOG_DATA) public data: any, private pluginUserService: PluginUserService) {
    super(dialogRef, data);
  }

  async ngOnInit() {
    const certificateIdPolicy = await this.pluginUserService.getPluginUserCertificatePolicy();
    this.certificateIdPattern = certificateIdPolicy.pattern;
    this.certificateIdMessage = certificateIdPolicy.validationMessage;

    window.setTimeout(() => this.certificate_id.nativeElement.focus(), 1000);
  }
}
