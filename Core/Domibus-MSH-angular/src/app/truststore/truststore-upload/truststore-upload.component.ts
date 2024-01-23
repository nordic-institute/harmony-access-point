import {Component, Inject, ViewChild} from '@angular/core';
import { MatLegacyDialogRef as MatDialogRef } from '@angular/material/legacy-dialog';
import {TrustStoreService} from '../support/trustore.service';
import {AbstractControl, UntypedFormBuilder, UntypedFormControl, UntypedFormGroup, NgControl, NgForm, Validators} from '@angular/forms';
import {MAT_LEGACY_DIALOG_DATA as MAT_DIALOG_DATA} from '@angular/material/legacy-dialog';

@Component({
  selector: 'app-truststore-upload',
  templateUrl: './truststore-upload.component.html',
  styleUrls: ['./truststore-upload.component.css'],
  providers: [TrustStoreService]
})
export class TrustStoreUploadComponent {

  truststoreForm: UntypedFormGroup;
  selectedFileName: string;
  fileSelected = false;

  @ViewChild('fileInput') fileInput;

  @ViewChild('passwordField') passwordField;

  constructor(public dialogRef: MatDialogRef<TrustStoreUploadComponent>, private fb: UntypedFormBuilder, @Inject(MAT_DIALOG_DATA) public data: any) {
    this.truststoreForm = fb.group({
      'password': new UntypedFormControl('', Validators.required),
      'allowChangingDiskStoreProps': new UntypedFormControl(false),
    });
  }

  public isFormValid(): boolean {
    return this.truststoreForm.valid && this.fileSelected;
  }

  public async submit() {
    if (!this.isFormValid()) {
      return;
    }
    const fileToUpload = this.fileInput.nativeElement.files[0];
    const password = this.truststoreForm.get('password').value;
    const allowChangingDiskStoreProps = this.truststoreForm.get('allowChangingDiskStoreProps').value;
    const result = {
      file: fileToUpload,
      password: password,
      allowChangingDiskStoreProps: allowChangingDiskStoreProps
    };
    this.dialogRef.close(result);
  }

  selectFile() {
    const fi = this.fileInput.nativeElement;
    const file = fi.files[0];
    this.selectedFileName = file.name;

    this.fileSelected = fi.files.length != 0;

    this.passwordField.nativeElement.focus();
  }

  public shouldShowErrors(field: NgControl | NgForm | AbstractControl): boolean {
    return (field.touched || field.dirty) && !!field.errors;
  }
}
