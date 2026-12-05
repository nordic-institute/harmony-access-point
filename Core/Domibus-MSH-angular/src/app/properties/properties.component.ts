import {
  AfterViewChecked,
  AfterViewInit,
  ChangeDetectorRef,
  Component,
  OnInit,
  TemplateRef,
  ViewChild
} from '@angular/core';
import {AlertService} from '../common/alert/alert.service';
import {PropertiesService, PropertyListModel, PropertyModel} from './support/properties.service';
import {SecurityService} from '../security/security.service';
import mix from '../common/mixins/mixin.utils';
import BaseListComponent from '../common/mixins/base-list.component';
import {ServerPageableListMixin} from '../common/mixins/pageable-list.mixin';
import FilterableListMixin from '../common/mixins/filterable-list.mixin';
import {HttpClient} from '@angular/common/http';
import {ApplicationContextService} from '../common/application-context.service';
import {ComponentName} from '../common/component-name-decorator';
import {DialogsService} from '../common/dialogs/dialogs.service';
import {
  AddNestedPropertyDialogComponent
} from './support/add-nested-property-dialog/add-nested-property-dialog.component';
import {ServerSortableListMixin} from '../common/mixins/sortable-list.mixin';
import {
  ConfigurationLock,
  configurationLockMessage,
  configurationLockRefusal,
  custodyMessage,
  custodyRefusal,
  LockedSubject
} from '../common/configuration-lock';

@Component({
  // moduleId: module.id,
  templateUrl: 'properties.component.html',
  styleUrls: ['properties.component.css'],
  providers: [PropertiesService]
})
@ComponentName('Domibus Properties')
export class PropertiesComponent extends mix(BaseListComponent)
  .with(FilterableListMixin, ServerPageableListMixin, ServerSortableListMixin)
  implements OnInit, AfterViewInit, AfterViewChecked {

  showGlobalPropertiesControl: boolean;

  @ViewChild('propertyValueTpl') propertyValueTpl: TemplateRef<any>;
  private inLostFocus: boolean;

  constructor(private applicationService: ApplicationContextService, private http: HttpClient, private propertiesService: PropertiesService,
              private alertService: AlertService, private securityService: SecurityService, private changeDetector: ChangeDetectorRef,
              private dialogsService: DialogsService) {
    super();
  }

  async ngOnInit() {
    super.ngOnInit();

    super.filter = {propertyName: '', showDomain: true, type: null, module: null, value: null, writable: true};
    this.showGlobalPropertiesControl = this.securityService.isCurrentUserSuperAdmin();

    this.propertiesService.loadPropertyTypes();
    this.filterData();
  }

  protected get GETUrl(): string {
    return PropertiesService.PROPERTIES_URL;
  }

  ngAfterViewInit() {
    this.columnPicker.allColumns = [
      {
        name: 'Property Name',
        prop: 'name',
        showInitially: true,
        width: 350,
        minWidth: 340
      },
      {
        name: 'Type',
        prop: 'type',
        showInitially: true,
        width: 140,
        minWidth: 130
      },
      // {
      //   name: 'Description',
      //   prop: 'description',
      //   width: 100,
      //   minWidth: 100,
      //   sortable: false
      // },
      {
        name: 'Module',
        prop: 'module',
        width: 100,
        minWidth: 90,
      },
      // {
      //   name: 'Section',
      //   prop: 'section',
      //   width: 100,
      //   minWidth: 90,
      //   sortable: false
      // },
      {
        name: 'Usage',
        prop: 'usageText',
        showInitially: true,
        width: 200,
        minWidth: 190
      },
      {
        name: 'With Fallback',
        prop: 'withFallback',
        width: 80,
        minWidth: 70,
        sortable: false
      },
      {
        name: 'Is Writable',
        prop: 'writable',
        width: 80,
        minWidth: 70,
        sortable: false
      },
      {
        name: 'Is Encrypted',
        prop: 'encrypted',
        width: 80,
        minWidth: 70,
        sortable: false
      },
      {
        name: 'Is Composable',
        prop: 'composable',
        width: 80,
        minWidth: 70,
        sortable: false
      },
      {
        cellTemplate: this.propertyValueTpl,
        name: 'Property Value',
        prop: 'value',
        showInitially: true,
        width: 370,
        minWidth: 370,
        sortable: false
      },

    ];

    this.columnPicker.selectedColumns = this.columnPicker.allColumns.filter(col => col.showInitially);
  }

  ngAfterViewChecked() {
    this.changeDetector.detectChanges();
  }

  public setServerResults(result: PropertyListModel) {
    super.count = result.count;
    let rows = result.items;
    rows.forEach(row => {
      row.originalValue = row.value;
    });
    super.rows = rows;
  }

  onPropertyValueFocus(row: PropertyModel) {
    if (row.timeoutId) {
      clearTimeout(row.timeoutId);
      row.timeoutId = null;
      return;
    }
    row.currentValueSet = true;
    row.currentValue = row.value;
    this.alertService.clearAlert();
  }

  onPropertyValueBlur(row: PropertyModel) {
    row.timeoutId = window.setTimeout(() => {
      this.revertProperty(row);
      row.timeoutId = null;
    }, 500);
  }

  canUpdate(row: PropertyModel): boolean {
    if (row && !row.currentValueSet) {
      return false;
    }
    return row && row.currentValue != row.value;
  }

  async updateProperty(row: PropertyModel) {
    try {
      row.oldValue = row.currentValue;
      row.currentValue = row.value;
      await this.propertiesService.updateProperty(row.name, row.value, row.type, this.filter.showDomain);
      row.originalValue = row.usedValue;
      // the row state the server actually left, read back rather than inferred from success
      const refreshed = await this.propertiesService.getProperty(row.name);
      row.hasStoreRow = refreshed.hasStoreRow;
      const isSecurityProfilesActiveProperty = row?.name === PropertiesService.SECURITY_PROFILES_ACTIVE;
      if (isSecurityProfilesActiveProperty) {
        this.alertService.success('Successfully updated the property ' + row.name + '. Please check the PMode and Parties configurations.');
      } else {
        this.alertService.success('Successfully updated the property ' + row.name);
      }
    } catch (ex) {
      row.currentValue = row.oldValue;
      this.revertProperty(row);
      const lock = configurationLockRefusal(ex);
      if (lock) {
        this.alertService.error('Could not update property ' + row.name + '. ' + configurationLockMessage(lock, this.lockSubject(row), row.name));
      } else if (custodyRefusal(ex)) {
        this.alertService.error('Could not update property ' + row.name + '. ' + custodyMessage());
      } else if (!ex.handled) {
        this.alertService.exception('Could not update property: ', ex);
      }
    }
  }

  revertProperty(row: PropertyModel) {
    row.value = row.currentValue;
  }

  async resetProperty(row: PropertyModel) {
    try {
      await this.propertiesService.resetProperty(row.name, this.filter.showDomain);
      // reflect the re-resolved (next-source) value the server fell back to
      const refreshed = await this.propertiesService.getProperty(row.name);
      row.value = refreshed.value;
      row.usedValue = refreshed.usedValue;
      row.originalValue = refreshed.usedValue;
      row.currentValue = refreshed.value;
      row.hasStoreRow = refreshed.hasStoreRow;
      this.alertService.success('Successfully reset the property ' + row.name + ' to its default');
    } catch (ex) {
      const lock = configurationLockRefusal(ex);
      if (lock) {
        this.alertService.error('Could not reset property ' + row.name + '. ' + configurationLockMessage(lock, this.lockSubject(row), row.name));
      } else if (custodyRefusal(ex)) {
        this.alertService.error('Could not reset property ' + row.name + '. ' + custodyMessage());
      } else if (!ex.handled) {
        this.alertService.exception('Could not reset property: ', ex);
      }
    }
  }

  get csvUrl(): string {
    return PropertiesService.PROPERTIES_URL + '/csv' + '?' + this.createAndSetParameters();
  }

  canWriteProperty(row: PropertyModel) {
    return row.writable && !row.composable && !row.locked && !row.editRefusedReason;
  }

  canResetProperty(row: PropertyModel) {
    return row.hasStoreRow && !row.editRefusedReason;
  }

  // a store password under the application's custody: writable by its native setters, never
  // as a plain value here
  underCustody(row: PropertyModel): boolean {
    return !row.locked && row.editRefusedReason === 'CUSTODY';
  }

  lockMessage(row: PropertyModel): string {
    const lock: ConfigurationLock = {
      lockedByChannel: row.lockedByChannel,
      lockedByVariable: row.lockedByVariable,
      reason: row.lockReason,
      editRefusedReason: row.editRefusedReason
    };
    return configurationLockMessage(lock, this.lockSubject(row), row.name);
  }

  custodyMessage(): string {
    return custodyMessage();
  }

  // a row the console cannot edit at all keeps the reason without a way out: removing the
  // variable would not hand it over, it would only take the value away from whoever needs it
  private lockSubject(row: PropertyModel): LockedSubject {
    return row.writable ? 'editableProperty' : 'readOnlyProperty';
  }

  async addNewNestedProperty(property: PropertyModel) {
    const data = await this.dialogsService.openAndThen(AddNestedPropertyDialogComponent, {data: property});
    if (!data) {
      return;
    }
    let propertyName = property.name + '.' + data.propertySuffix;
    try {
      if (await this.propertyExists(propertyName)) {
        this.alertService.error(`There is already a property with the name ${propertyName}. Please update it instead if this is the intention`);
        return;
      }

      const newProp: PropertyModel = JSON.parse(JSON.stringify(property));
      newProp.name = propertyName;
      newProp.value = data.propertyValue;
      newProp.composable = false;
      await this.propertiesService.updateProperty(newProp.name, newProp.value, newProp.type, this.filter.showDomain);
      newProp.hasStoreRow = true;

      super.rows = [...this.rows, newProp];
      super.count = this.rows.length;
    } catch (e) {
      this.alertService.exception(`Error trying to add a property with the name ${propertyName}.`, e);
    }
  }

  async propertyExists(propertyName: string): Promise<boolean> {
    try {
      const existing = await this.propertiesService.getProperty(propertyName);
      return existing != null;
    } catch (ex) {
      return false;
    }
  }

  syncValues(row: PropertyModel) {
    row.value = row.usedValue;
    this.updateProperty(row);
  }
}


