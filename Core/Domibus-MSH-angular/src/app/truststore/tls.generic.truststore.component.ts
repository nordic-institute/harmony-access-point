import {ChangeDetectorRef, Component, OnInit} from '@angular/core';
import 'rxjs/add/operator/map';
import 'rxjs/add/operator/catch';
import {TrustStoreService} from './support/trustore.service';
import {AlertService} from '../common/alert/alert.service';
import {HttpClient} from '@angular/common/http';
import {ApplicationContextService} from '../common/application-context.service';
import {ComponentName} from '../common/component-name-decorator';
import {BaseTruststoreComponent} from './base-truststore.component';
import {FileUploadValidatorService} from '../common/file-upload-validator.service';
import {DialogsService} from '../common/dialogs/dialogs.service';

@Component({
  selector: 'app-tls-truststore',
  templateUrl: './base-truststore.component.html',
  providers: [TrustStoreService]
})
@ComponentName('TLS Generic TrustStore')
export class TLSGenericTruststoreComponent extends BaseTruststoreComponent implements OnInit {

  constructor(applicationService: ApplicationContextService, http: HttpClient, trustStoreService: TrustStoreService,
              alertService: AlertService, changeDetector: ChangeDetectorRef,
              fileUploadValidatorService: FileUploadValidatorService, dialogsService: DialogsService) {
    super(applicationService, http, trustStoreService, alertService, changeDetector, fileUploadValidatorService, trustStoreService, dialogsService);

    this.BASE_URL = 'rest/internal/admin/tlsgenerictruststore';
    this.CSV_URL = this.BASE_URL + '/entries/csv';
    this.DOWNLOAD_URL = this.BASE_URL;
    this.UPLOAD_URL = this.BASE_URL;
    this.LIST_ENTRIES_URL = this.BASE_URL + '/entries';
    this.ADD_CERTIFICATE_URL = this.BASE_URL + '/entries';
    this.REMOVE_CERTIFICATE_URL = this.BASE_URL + '/entries/alias';

    this.canHandleCertificates = true;
  }

  ngOnInit(): void {
    super.ngOnInit();
  }

  protected onLoadDataError(error) {
    // TODO see about this
    if (error.error && error.error.message && error.error.message.includes('TLS truststore is not available since client authentication is not enabled')) {
      this.alertService.info(`Error loading data for '${this.name}' component:`, error);
    } else {
      this.alertService.exception(`Error loading data for '${this.name}' component:`, error);
      error.handled = true;
    }
  }

  protected getUploadDialogParams() {
    return {legacy: true, legacyVisible: false, title: 'Upload TLS Generic truststore', description: ''};
  }

}
