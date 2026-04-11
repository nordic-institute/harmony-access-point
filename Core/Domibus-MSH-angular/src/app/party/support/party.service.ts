import {Injectable} from '@angular/core';
import {HttpClient} from '@angular/common/http';
import {CertificateRo, PartyFilteredResult, PartyResponseRo, ProcessRo} from './party';
import {Observable} from 'rxjs/Observable';
import {FileUploadValidatorService} from '../../common/file-upload-validator.service';
import {PartyIdTypeValidation} from './partyIdTypeValidation';
import {PropertiesService} from '../../properties/support/properties.service';

/**
 * @author Thomas Dussart
 * @author Ion Perpegel
 * @since 4.0
 */

@Injectable()
export class PartyService {
  private static readonly url = 'rest/internal/admin/party';
  static readonly CERTIFICATE: string = PartyService.url + '/{partyName}/certificate';
  static readonly LIST_PROCESSES: string = PartyService.url + '/processes';
  static readonly LIST_PARTIES: string = PartyService.url + '/list?pageSize=0';
  static readonly UPDATE_PARTIES: string = PartyService.url + '/update';
  static readonly CSV_PARTIES: string = PartyService.url + '/csv';

  constructor(private http: HttpClient, private fileUploadValidatorService: FileUploadValidatorService,
              private propertiesService: PropertiesService) {
  }

  uploadCertificate(payload, partyName: string): Observable<CertificateRo> {
    return this.http.put<CertificateRo>(PartyService.CERTIFICATE.replace('{partyName}', partyName), payload);
  }

  getCertificate(partyName: string): Observable<CertificateRo> {
    return this.http.get<CertificateRo>(PartyService.CERTIFICATE.replace('{partyName}', partyName));
  }

  async getData(activeFilter): Promise<any> {
    const serverCalls: [Promise<PartyFilteredResult>, Promise<ProcessRo[]>] = [
      this.listParties(activeFilter.name, activeFilter.type, activeFilter.endPoint,
        activeFilter.partyID, activeFilter.process, activeFilter.process_role).toPromise(),
      this.listProcesses().toPromise()
    ];
    return Promise.all(serverCalls);
  }

  listProcesses(): Observable<ProcessRo[]> {
    return this.http.get<ProcessRo[]>(PartyService.LIST_PROCESSES)
      .catch(() => Observable.throw('No processes found'));
  }

  listParties(name: string, type: string, endPoint: string, partyId: string, process: string, process_role: string)
    : Observable<PartyFilteredResult> {

    return this.http.get<PartyResponseRo[]>(PartyService.LIST_PARTIES).map(allRecords => {
      let records = allRecords.slice();

      if (name) {
        records = records.filter(party => party.name === name);
      }
      if (type != 'ALL') {
        records = records.filter(party => party.dynamic === (type == 'DYNAMIC'));
      }
      if (endPoint) {
        records = records.filter(party => party.endpoint === endPoint);
      }
      if (partyId) {
        records = records.filter(party => party.identifiers.filter(x => x.partyId === partyId).length > 0);
      }
      if (process) {
        let query: string = process + '(';
        records = records.filter(party => party.joinedProcesses.indexOf(query) >= 0);
      }
      if (process_role) {
        let query1: string = (process || '') + process_role;
        let query2: string = (process || '') + '(IR)';
        records = records.filter(party => party.joinedProcesses.indexOf(query1) >= 0 || party.joinedProcesses.indexOf(query2) >= 0);
      }

      return {data: records, allData: allRecords};
    }).catch(() => Observable.throw('No parties found'));

  }

  getFilterPath(name: string, endPoint: string, partyId: string, process: string) {
    let result = '?';

    if (name) {
      result += 'name=' + name + '&';
    }
    if (endPoint) {
      result += 'endPoint=' + endPoint + '&';
    }
    if (partyId) {
      result += 'partyId=' + partyId + '&';
    }
    if (process) {
      result += 'process=' + process + '&';
    }
    return result;
  }

  initParty() {
    const newParty = new PartyResponseRo();
    newParty.processesWithPartyAsInitiator = [];
    newParty.processesWithPartyAsResponder = [];
    newParty.identifiers = [];
    newParty.securityProfile = null;
    return newParty;
  }

  updateParties(partyList: PartyResponseRo[]): Promise<any> {
    return this.http.put(PartyService.UPDATE_PARTIES, partyList).toPromise();
  }

  async validateParties(partyList: PartyResponseRo[]) {
    this.validateIdentifiers(partyList);
    await this.validateCertificates(partyList);
  }

  async getPartyIdTypeValidation(): Promise<PartyIdTypeValidation> {
    const pattern = await this.propertiesService.getDomainOrGlobalPropertyValue('domibus.partIdType.validation.pattern', true);
    const message = await this.propertiesService.getDomainOrGlobalPropertyValue('domibus.partIdType.validation.message', true);
    return new PartyIdTypeValidation(pattern, message);
  }

  private validateIdentifiers(partyList: PartyResponseRo[]) {
    const partiesWithoutIdentifiers = partyList.filter(party => party.identifiers == null || party.identifiers.length === 0);
    if (partiesWithoutIdentifiers.length > 0) {
      const names = partiesWithoutIdentifiers.map(party => party.name).join(',');
      throw new Error('The following parties do not have any identifiers set:' + names);
    }
  }

  private async validateCertificates(partyList: PartyResponseRo[]) {
    const parties = partyList.filter(party => party.certificateContent != null);
    await this.validatePartiesCertificate(parties);
  }

  private async validatePartiesCertificate(parties: PartyResponseRo[]) {
    let errors = await Promise.all(
      parties.map(async (party: PartyResponseRo) => {
        try {
          await this.fileUploadValidatorService.validateStringSize(party.certificateContent);
        } catch (ex) {
          return new Error(`${party.name} party certificate: ${ex.message} `);
        }
      })
    );
    errors = errors.filter(err => err != null);
    if (errors.length > 0) {
      let message = errors.map(err => err.message).join('<br>');
      throw new Error(message);
    }
  }

}
