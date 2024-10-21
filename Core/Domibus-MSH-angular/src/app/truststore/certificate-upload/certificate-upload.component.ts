import {Component, Inject, OnInit, ViewChild} from '@angular/core';
import {MAT_DIALOG_DATA, MatDialogRef} from '@angular/material/dialog';
import {TrustStoreService} from '../support/trustore.service';
import {
  AbstractControl,
  NgControl,
  NgForm,
  UntypedFormBuilder,
  UntypedFormControl,
  UntypedFormGroup,
  Validators
} from '@angular/forms';

@Component({
  selector: 'app-certificate-upload',
  templateUrl: './certificate-upload.component.html',
  styleUrls: ['./certificate-upload.component.css'],
  providers: [TrustStoreService]
})
export class CertificateUploadComponent implements OnInit {

  truststoreForm: UntypedFormGroup;
  selectedFileName: string;
  fileSelected = false;

  @ViewChild('fileInput') fileInput;
  securityProfiles: String[];
  certificatePurposes: String[];

  constructor(public dialogRef: MatDialogRef<CertificateUploadComponent>,
              private fb: UntypedFormBuilder, @Inject(MAT_DIALOG_DATA) public data: any,
              private trustStoreService: TrustStoreService) {
    this.truststoreForm = fb.group({
      'alias': new UntypedFormControl('', Validators.required),
      'securityProfile': new UntypedFormControl(''),
      'certificatePurpose': new UntypedFormControl(''),
    });

  }

  async ngOnInit() {
    this.securityProfiles = await this.trustStoreService.getSecurityProfiles();
    this.certificatePurposes = await this.trustStoreService.getCertificatePurposes();
  }

  public isFormValid(): boolean {
    return this.truststoreForm.valid && this.fileSelected;
  }

  public async submit() {
    if (!this.isFormValid()) {
      return;
    }
    const fileToUpload = this.fileInput.nativeElement.files[0];
    const alias = this.truststoreForm.get('alias').value;
    const result = {
      file: fileToUpload,
      partyName: alias,
      securityProfile: 'RSA',
      certificatePurpose: 'SIGN'
    };
    this.dialogRef.close(result);
  }

  selectFile() {
    const fi = this.fileInput.nativeElement;
    const file = fi.files[0];
    this.selectedFileName = file.name;

    this.fileSelected = fi.files.length != 0;
  }

  public shouldShowErrors(field: NgControl | NgForm | AbstractControl): boolean {
    return (field.touched || field.dirty) && !!field.errors;
  }
}
