import {AfterViewInit, ChangeDetectorRef, Component, OnInit} from '@angular/core';
import {HttpClient} from '@angular/common/http';
import {AlertService} from 'app/common/alert/alert.service';
import {MatDialog} from '@angular/material/dialog';
import {PmodeUploadComponent} from '../upload/pmode-upload.component';
import * as FileSaver from 'file-saver';
import {DirtyOperations} from 'app/common/dirty-operations';
import {DateService} from 'app/common/customDate/date.service';
import {DialogsService} from '../../common/dialogs/dialogs.service';
import {ApplicationContextService} from '../../common/application-context.service';
import {DomainService} from '../../security/domain.service';
import {Domain} from '../../security/domain';
import * as ace from 'ace-builds';
import 'ace-builds/src-noconflict/ext-searchbox';
import 'ace-builds/src-noconflict/theme-chrome';
import 'ace-builds/src-noconflict/mode-xml';

@Component({
  templateUrl: 'currentPMode.component.html',
  providers: [],
  styleUrls: ['./currentPMode.component.css']
})

/**
 * PMode Component Typescript
 */
export class CurrentPModeComponent implements OnInit, AfterViewInit, DirtyOperations {
  static readonly PMODE_URL: string = 'rest/internal/admin/pmode';
  static readonly PMODE_CSV_URL: string = CurrentPModeComponent.PMODE_URL + '/csv';

  private ERROR_PMODE_EMPTY = 'As PMode is empty, no file was downloaded.';

  public pModeExists = false;
  private pModeContents = '';
  private pModeContentsDirty = false;
  private isLoaded = false;

  current: any;

  deleteList = [];

  currentDomain: Domain;

  /**
   * Downloader for the XML file
   * @param data
   * @param date
   * @param domain
   */
  private static downloadFile(data: any, date: string, domain: string) {
    const blob = new Blob([data], {type: 'text/xml'});
    let filename = 'PMode';
    if (domain) {
      filename += '-' + domain;
    }
    if (date !== '') {
      filename += '-' + date;
    }
    filename += '.xml';
    FileSaver.saveAs(blob, filename);
  }

  /**
   * Constructor
   * @param {Http} http Http object used for the requests
   * @param {AlertService} alertService Alert Service object used for alerting success and error messages
   * @param {MatDialog} dialog Object used for opening dialogs
   */
  constructor(private applicationService: ApplicationContextService, private http: HttpClient, private alertService: AlertService,
              private dialogsService: DialogsService, private domainService: DomainService, private dateService: DateService, private cdr: ChangeDetectorRef) {
  }

  /**
   * NgOnInit method
   */
  ngOnInit() {
    this.pModeExists = false;

    this.getCurrentEntry();
    this.domainService.getCurrentDomain().subscribe((domain: Domain) => this.currentDomain = domain);
  }

  ngAfterViewInit() {

  }

  /**
   * Gets the current PMode entry
   */
  getCurrentEntry() {
    this.isLoaded = false;
    this.pModeContentsDirty = false;
    this.http.get(CurrentPModeComponent.PMODE_URL + '/current').subscribe(res => {
      if (res) {
        this.current = res;
        this.getActivePMode();
      } else {
        this.current = null;
        this.pModeExists = false;
      }
    })
  }

  /**
   * Get Request for the Active PMode XML
   */
  getActivePMode() {
    if (this.current && this.current.id) {
      this.pModeContentsDirty = false;
      this.http.get(CurrentPModeComponent.PMODE_URL + '/' + this.current.id + '?noAudit=true', {
        observe: 'response',
        responseType: 'text'
      }).subscribe(res => {
        const HTTP_OK = 200;
        if (res.status === HTTP_OK) {
          this.pModeExists = true;
          this.pModeContents = res.body;

          setTimeout(() => {
            this.setEditor(this.pModeContents);
            this.isLoaded = true;
          }, 200);
        } else {
          this.pModeExists = false;
        }
      }, () => {
        this.pModeExists = false;
      })
    }
  }

  setEditor(text) {
    const self = this;

    const editor = ace.edit('code_id');
    ace.config.set('basePath', '/assets/ace'); // Set the base path
    editor.setTheme('ace/theme/chrome');
    editor.session.setMode('ace/mode/xml');
    editor.session.setValue(text);

    editor.getSession().on('change', function () {
      console.log('change')
      const updatedContent = editor.getSession().getValue();
      self.pModeContents = updatedContent;
      this.pModeContentsDirty = true;
      self.cdr.detectChanges();
    });
  }
  /**
   * Method called when Upload button is clicked
   */
  upload() {
    this.dialogsService.open(PmodeUploadComponent)
      .afterClosed().subscribe(() => {
      this.getCurrentEntry();
    });
  }

  /**
   * Method called when Download button or icon is clicked
   * @param id The id of the selected entry on the DB
   */
  download(pmode) {
    if (this.pModeExists) {
      this.http.get(CurrentPModeComponent.PMODE_URL + '/' + pmode.id, {
        observe: 'response',
        responseType: 'text'
      }).subscribe(res => {
        const uploadDateStr = this.dateService.format(new Date(pmode.configurationDate));
        CurrentPModeComponent.downloadFile(res.body, uploadDateStr, this.currentDomain.name);
      }, err => {
        this.alertService.exception('Error downloading PMode:', err);
      });
    } else {
      this.alertService.error(this.ERROR_PMODE_EMPTY);
    }
  }

  /**
   * Method called when 'Save' button is clicked
   */
  save() {
    this.uploadPmodeContent();
  }

  private uploadPmodeContent() {
    if (!this.pModeContents || !this.pModeContents.trim()) {
      this.alertService.error('Cannot save an empty pMode!');
      return;
    }
    this.dialogsService.open(PmodeUploadComponent, {
      data: {pModeContents: this.pModeContents}
    }).afterClosed().subscribe(result => {
      if (result && result.done) {
        this.getCurrentEntry();
      }
    });
  }

  /**
   * Method called when 'Cancel' button is clicked
   */
  async cancel() {
    const cancel = await this.dialogsService.openCancelDialog();
    if (cancel) {
      this.getCurrentEntry();
    }
  }

  /**
   * Method that checks if 'Save' button should be enabled
   * @returns {boolean} true, if button can be enabled; and false, otherwise
   */
  canSave(): boolean {
    return this.pModeExists && this.pModeContentsDirty
      // && (!!this.pModeContents && !!this.pModeContents.trim());
  }

  /**
   * Method that checks if 'Cancel' button should be enabled
   * @returns {boolean} true, if button can be enabled; and false, otherwise
   */
  canCancel(): boolean {
    return this.pModeExists && this.pModeContentsDirty;
  }

  /**
   * Method that checks if 'Upload' button should be enabled
   * @returns {boolean} true, if button can be enabled; and false, otherwise
   */
  canUpload(): boolean {
    return !this.pModeExists || !this.pModeContentsDirty;
  }

  /**
   * Method that checks if 'Download' button should be enabled
   * @returns {boolean} true, if button can be enabled; and false, otherwise
   */
  canDownload(): boolean {
    return this.pModeExists && !this.pModeContentsDirty;
  }

  /**
   * Method called when the pmode text is changed by the user
   */
  // textChanged($event) {
  //   if (!this.isLoaded) {
  //     return;
  //   }
  //
  //   console.debug('textChanged ' + $event?.length);
  //   this.pModeContentsDirty = true;
  // }

  /**
   * IsDirty method used for the IsDirtyOperations
   * @returns {boolean}
   */
  isDirty(): boolean {
    return this.canCancel();
  }
}

