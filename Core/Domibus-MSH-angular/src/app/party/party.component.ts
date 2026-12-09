import {
  AfterViewChecked,
  AfterViewInit,
  ChangeDetectorRef,
  Component,
  OnInit,
  TemplateRef,
  ViewChild
} from '@angular/core';
import {PartyService} from './support/party.service';
import {PartyFilteredResult, PartyResponseRo, ProcessRo} from './support/party';
import {AlertService} from '../common/alert/alert.service';
import {PartyDetailsComponent} from './party-details/party-details.component';
import {DirtyOperations} from '../common/dirty-operations';
import {CurrentPModeComponent} from '../pmode/current/currentPMode.component';
import {HttpClient} from '@angular/common/http';
import mix from '../common/mixins/mixin.utils';
import BaseListComponent from '../common/mixins/base-list.component';
import {ClientFilterableListMixin} from '../common/mixins/filterable-list.mixin';
import ModifiableListMixin from '../common/mixins/modifiable-list.mixin';
import {DialogsService} from '../common/dialogs/dialogs.service';
import {ClientPageableListMixin} from '../common/mixins/pageable-list.mixin';
import {ApplicationContextService} from '../common/application-context.service';
import {ComponentName} from '../common/component-name-decorator';
import {Server} from '../security/Server';
import {
  configurationLockMessage,
  configurationLockRefusal,
  immutableDeliveryMessage,
  immutableDeliveryRefusal
} from '../common/configuration-lock';

const SAVED_WITHOUT_CERTIFICATE_UPDATE =
  'The party list was saved. The update of certificates in the truststore was not completed.';

const CERTIFICATE_REMOVAL_NOT_GUARANTEED =
  'Removing a party does not guarantee that its certificate is removed from the truststore.'
  + ' Check the truststore on the Truststore page and manage its certificates where the deployment delivers it.';

const SCREEN_NOT_UPDATED = 'The screen could not be updated. Reload the page before continuing.';

/**
 * @author Thomas Dussart, Ion Perpegel
 * @since 4.0
 */

@Component({
  selector: 'app-party',
  providers: [PartyService],
  templateUrl: './party.component.html',
  styleUrls: ['./party.component.css']
})
@ComponentName('Parties')
export class PartyComponent extends mix(BaseListComponent)
  .with(ClientFilterableListMixin, ModifiableListMixin, ClientPageableListMixin)
  implements OnInit, DirtyOperations, AfterViewInit, AfterViewChecked {

  @ViewChild('rowActions') rowActions: TemplateRef<any>;
  @ViewChild('rowWithDateFormatTpl') public rowWithDateFormatTpl: TemplateRef<any>;
  @ViewChild('partyTypeTpl') public partyTypeTpl: TemplateRef<any>;
  @ViewChild('securityProfileTpl') public securityProfileTpl: TemplateRef<any>;

  allRows: PartyResponseRo[];

  newParties: PartyResponseRo[];
  updatedParties: PartyResponseRo[];
  deletedParties: PartyResponseRo[];

  allProcesses: string[];

  pModeExists: boolean;

  types = [{title: 'ALL', value: 'ALL'}, {title: 'STATIC', value: 'STATIC'}, {title: 'DYNAMIC', value: 'DYNAMIC'}];

  constructor(private applicationService: ApplicationContextService, private dialogsService: DialogsService,
              public partyService: PartyService, public alertService: AlertService, private http: HttpClient,
              private changeDetector: ChangeDetectorRef) {
    super();
  }

  async ngOnInit() {
    super.ngOnInit();

    this.allRows = [];

    this.newParties = [];
    this.updatedParties = [];
    this.deletedParties = [];

    super.filter = {type: 'ALL'};

    const res = await this.http.get<any>(CurrentPModeComponent.PMODE_URL + '/current').toPromise();
    if (res) {
      this.pModeExists = true;
      this.filterData();
    } else {
      this.pModeExists = false;
    }
  }

  ngAfterViewInit() {
    this.initColumns();
  }

  ngAfterViewChecked() {
    this.changeDetector.detectChanges();
  }

  isDirty(): boolean {
    return this.newParties.length + this.updatedParties.length + this.deletedParties.length > 0;
  }

  resetDirty() {
    this.newParties.length = 0;
    this.updatedParties.length = 0;
    this.deletedParties.length = 0;
  }

  async getDataAndSetResults(): Promise<any> {
    // console.log('this.activeFilter=', this.activeFilter)
    return this.partyService.getData(this.activeFilter).then(data => {
      const partiesRes: PartyFilteredResult = data[0];
      const processes: ProcessRo[] = data[1];

      this.allProcesses = processes.map(el => el.name);

      this.allRows = partiesRes.allData;
      super.rows = partiesRes.data;
      super.count = this.allRows.length;

      this.resetDirty();
    });
  }

  initColumns() {
    this.columnPicker.allColumns = [
      {
        name: 'Party Name',
        prop: 'name',
        width: 200,
        minWidth: 190,
      },
      {
        name: 'Type',
        prop: 'dynamic',
        cellTemplate: this.partyTypeTpl,
        width: 100,
        minWidth: 100,
      },
      {
        name: 'End Point',
        prop: 'endpoint',
        width: 450,
        minWidth: 440,
      },
      {
        name: 'Party Id',
        prop: 'joinedIdentifiers',
        width: 200,
        minWidth: 190,
      },
      {
        name: 'Process (I=Initiator, R=Responder, IR=Both)',
        prop: 'joinedProcesses',
        width: 350,
        minWidth: 340,
      },
      {
        name: 'Modified',
        prop: 'modificationTime',
        cellTemplate: this.rowWithDateFormatTpl,
        width: 200,
        minWidth: 190
      },
      {
        name: 'Security Profile',
        prop: 'securityProfile',
        cellTemplate: this.securityProfileTpl,
        width: 120,
        minWidth: 120,
      },
      {
        cellTemplate: this.rowActions,
        name: 'Actions',
        prop: 'actions',
        width: 150,
        minWidth: 140,
        canAutoResize: true,
        sortable: false
      }
    ];
    this.columnPicker.selectedColumns = this.columnPicker.allColumns.filter(col => {
      return ['name', 'dynamic', 'endpoint', 'joinedIdentifiers', 'joinedProcesses', 'securityProfile', 'actions']
        .indexOf(col.prop) !== -1
    })
  }

  get csvUrl(): string {
    return PartyService.CSV_PARTIES
      + this.partyService.getFilterPath(this.activeFilter.name, this.activeFilter.endPoint, this.activeFilter.partyID, this.activeFilter.process);
  }

  canAdd() {
    return !!this.pModeExists && super.canAdd();
  }

  canEdit() {
    return !!this.pModeExists && super.canEdit();
  }

  canEditRow(row: any) {
    return true;
  }

  canDelete(): boolean {
    return super.canEdit();
  }

  async doSave(): Promise<any> {
    try {
      await this.partyService.validateParties(this.allRows)
    } catch (err) {
      this.alertService.exception('Party validation error: <br>', err);
      return false;
    }

    return this.partyService.updateParties(this.allRows)
      .then((res) => {
        this.resetDirty();
        return res;
      })
      .catch((err) => {
        const lock = configurationLockRefusal(err);
        if (lock) {
          return this.reloadAndReportPartialSave(configurationLockMessage(lock, 'storeUpload'));
        }
        const delivery = immutableDeliveryRefusal(err);
        if (delivery) {
          return this.reloadAndReportPartialSave(immutableDeliveryMessage(delivery));
        }
        throw err;
      });
  }

  /**
   * Awaits the page's own fetch rather than loadServerData(), which reports its own failure and would
   * raise a second alert. A selection that outlives the rows it points into makes Delete remove the
   * last row, so it is emptied with them. False tells the shared save the outcome is already reported.
   */
  private async reloadAndReportPartialSave(causeAndWayOut: string): Promise<boolean> {
    const reloaded = await this.getDataAndSetResults().then(() => true, () => false);
    if (reloaded) {
      this.selected.length = 0;
    }
    const report = [SAVED_WITHOUT_CERTIFICATE_UPDATE, causeAndWayOut, CERTIFICATE_REMOVAL_NOT_GUARANTEED].join(' ');
    this.alertService.warning(reloaded ? report : `${report} ${SCREEN_NOT_UPDATED}`, null);
    return false;
  }

  async add() {
    if (this.isBusy()) {
      return;
    }

    this.setPage(this.getLastPage());

    const newParty = this.partyService.initParty();
    this.rows.push(newParty);
    this.allRows.push(newParty);

    this.selected.length = 0;
    this.selected.push(newParty);
    super.count++;

    this.newParties.push(newParty);
    const ok = await this.edit(newParty);
    if (!ok) {
      this.delete();
    }
    super.rows = [...this.rows];
  }

  delete() {
    if (this.isSaving) {
      return;
    }
    if (!this.selected || this.selected.length == 0) {
      return;
    }

    this.deleteRow(this.selected[0])
  }

  deleteRow(row) {
    if (!row) {
      return;
    }

    this.rows.splice(this.rows.indexOf(row), 1);
    this.allRows.splice(this.allRows.indexOf(row), 1);
    super.rows = [...this.rows];

    this.selected.length = 0;
    super.count--;

    if (this.newParties.indexOf(row) < 0) {
      this.deletedParties.push(row);
    } else {
      this.newParties.splice(this.newParties.indexOf(row), 1);
    }
  }

  async edit(row?): Promise<boolean> {
    row = row || this.selected[0];

    await this.manageCertificate(row);

    const edited = JSON.parse(JSON.stringify(row)); // clone
    const allProcessesCopy = JSON.parse(JSON.stringify(this.allProcesses));

    const dialogRef = this.dialogsService.open(PartyDetailsComponent, {
      data: {
        edit: edited,
        allProcesses: allProcessesCopy,
        readOnly: row.dynamic
      }
    });

    const ok = await dialogRef.afterClosed().toPromise();
    if (ok) {
      const rowCopy: PartyResponseRo = JSON.parse(JSON.stringify(row));
      // just for the sake of comparison
      rowCopy.processesWithPartyAsInitiator.forEach(el => el.entityId = 0);
      rowCopy.processesWithPartyAsResponder.forEach(el => el.entityId = 0);

      // normalize securityProfile for comparison: treat '' and null as equivalent
      const normalizeSecurityProfile = (sp: any) => (sp === '' || sp === undefined) ? null : sp;
      rowCopy.securityProfile = normalizeSecurityProfile(rowCopy.securityProfile);
      edited.securityProfile = normalizeSecurityProfile(edited.securityProfile);

      if (JSON.stringify(rowCopy) === JSON.stringify(edited)) {
        // nothing changed
        return;
      }

      Object.assign(row, edited);
      row.name = edited.name;
      super.rows = [...this.rows];

      if (this.updatedParties.indexOf(row) < 0) {
        this.updatedParties.push(row);
      }
    }

    return ok;
  }

  async manageCertificate(party: PartyResponseRo) {
    if (party.name && this.isPersisted(party) && party.certificate === undefined) {
      try {
        const cert = await this.partyService.getCertificate(party.name).toPromise();
        party.certificate = cert;
      } catch (ex) {
        if (this.isCertificateNotFound(ex)) {
          party.certificate = null;
        } else {
          this.alertService.exception(`Could not get the certificate for the party ${party.name}`, ex);
        }
      }
    }
  }

  private isCertificateNotFound(ex) {
    return ex.status == Server.HTTP_NOTFOUND;
  }

  private isPersisted(party: PartyResponseRo) {
    return party.entityId != null;
  }

  OnSort() {
    super.resetFilters();
  }

  getEditText() {
    if (!this.selected || this.selected.length == 0) {
      return 'Edit';
    }
    return this.selected[0].dynamic ? 'View' : 'Edit';
  }
}
