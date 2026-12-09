import {HttpClient} from '@angular/common/http';
import {AlertService} from 'app/common/alert/alert.service';
import {Injectable} from '@angular/core';
import {TrustStoreEntry} from './trustore.model';
import * as FileSaver from 'file-saver';
import {ValidationResponseRO} from '../../common/alert/support/multiple-items-response';

/**
 * @Author Dussart Thomas
 * @Since 3.3
 */

@Injectable()
export class TrustStoreService {
  securityProfiles: string[];
  certificatePurposes: string[];

  constructor(private http: HttpClient, private alertService: AlertService) {
  }

  getEntries(url): Promise<TrustStoreEntry[]> {
    return this.http.get<TrustStoreEntry[]>(url).toPromise();
  }

  uploadFile(url, props): Promise<ValidationResponseRO> {
    console.log('uploadFile url=', url)
    let input = new FormData();
    Object.keys(props).forEach(key => input.append(key, props[key]));
    return this.http.post<ValidationResponseRO>(url, input).toPromise();
  }

  /**
   * Local persister for the jks file
   * @param data
   */
  saveTrustStoreFile(data: any, filename: string = 'TrustStore.jks') {
    const blob = new Blob([data], {type: 'application/octet-stream'});
    FileSaver.saveAs(blob, filename, false);
  }

  removeCertificate(url: string, cert: any): Promise<string> {
    const deleteUrl = url.replace('alias', cert.name);
    return this.http.delete<string>(deleteUrl).toPromise();
  }

  reloadStore(url = 'rest/internal/admin/truststore/reset') {
    return this.http.post<any>(url, null).toPromise();
  }

  async getSecurityProfiles(): Promise<string[]> {
    if (this.securityProfiles) {
      return this.securityProfiles;
    }
    this.securityProfiles = await this.http.get<string[]>('rest/internal/admin/truststore/securityProfiles').toPromise();
    return this.securityProfiles;
  }

  async getCertificatePurposes() {
    if (this.certificatePurposes) {
      return this.certificatePurposes;
    }
    this.certificatePurposes = await this.http.get<string[]>('rest/internal/admin/truststore/certificatePurposes').toPromise();
    return this.certificatePurposes;
  }
}
