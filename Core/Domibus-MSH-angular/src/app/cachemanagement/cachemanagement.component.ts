import {
  AfterViewChecked,
  AfterViewInit,
  ChangeDetectorRef,
  Component,
  OnInit,
  TemplateRef,
  ViewChild
} from '@angular/core';
import {ComponentName} from "../common/component-name-decorator";
import mix from "../common/mixins/mixin.utils";
import BaseListComponent from "../common/mixins/base-list.component";
import ModifiableListMixin from "../common/mixins/modifiable-list.mixin";
import {ApplicationContextService} from "../common/application-context.service";
import {HttpClient, HttpErrorResponse} from "@angular/common/http";
import {AlertService} from "../common/alert/alert.service";
import {DialogsService} from "../common/dialogs/dialogs.service";
import {Cache} from "./support/cache";
import {SortType} from "@swimlane/ngx-datatable";
import FilterableListMixin from "../common/mixins/filterable-list.mixin";
import {CacheEntry} from "./support/cacheentry";
import {ClientPageableListMixin} from "../common/mixins/pageable-list.mixin";
import {ClientSortableListMixin} from "../common/mixins/sortable-list.mixin";

@Component({
  templateUrl: './cachemanagement.component.html',
  styleUrls: ['./cachemanagement.component.css'],
  providers: []
})
@ComponentName('Cache Management')
export class CacheManagementComponent extends mix(BaseListComponent)
  .with(ModifiableListMixin, FilterableListMixin, ClientPageableListMixin, ClientSortableListMixin)
  implements OnInit, AfterViewInit, AfterViewChecked {

  static readonly CACHE_RESOURCE_URL: string = 'rest/internal/admin/caches';

  caches: Cache[];
  filteredCaches: Cache[];
  _selectedCache: Cache;

  cacheEntries: CacheEntry[];
  SortType = SortType;

  @ViewChild('rowActions') rowActions: TemplateRef<any>;

  constructor(private applicationService: ApplicationContextService, private http: HttpClient, private alertService: AlertService,
              protected dialogsService: DialogsService, private changeDetector: ChangeDetectorRef) {
    super();
  }

  ngOnInit() {
    super.ngOnInit();
    this.loadServerData();
  }



  ngAfterViewInit() {
    this.columnPicker.allColumns = [
      {
        name: 'Cache Entry Key',
        prop: 'key',
        showInitially: true,
        sortable: true,
        width: 350,
        minWidth: 340
      },
      {
        name: 'Value',
        prop: 'value',
        showInitially: true,
        sortable: false,
        width: 350,
        minWidth: 340
      },
      {
        name: 'Actions',
        cellTemplate: this.rowActions,
        showInitially: true,
        sortable: false,
        width: 350,
        minWidth: 340
      }
    ];
    this.columnPicker.selectedColumns = this.columnPicker.allColumns;
    super.hasDownloadButton = false;
  }

  async getDataAndSetResults(): Promise<any> {
    await this.loadCaches();
  }

  async loadCaches(): Promise<void> {
    const result = await this.http.get<Array<string>>(this.getUrlListCaches()).toPromise();
    const newRows: Cache[] = [];
    if (result) {
      for (let cache of result) {
        let cacheEntry: Cache = new Cache(cache);
        newRows.push(cacheEntry);
      }
      newRows.sort((a, b) => (a.name > b.name) ? 1 : ((b.name > a.name) ? -1 : 0));
      this.filteredCaches = newRows;
      this.caches = newRows;
    }
  }

  //properties
  get selectedCache(): any {
    return this._selectedCache;
  }

  set selectedCache(value: Cache) {
    const oldVal = this._selectedCache;
    this._selectedCache = value;
    this.onSelectCache(value, oldVal);
  }

  // event handlers
  onSelectCache(newSelection: Cache, oldSelection: Cache): Promise<boolean> {
    if (!newSelection) {
      this.populateCacheEntryGrid([]);
      return ;
    }
    let urlCacheView = this.getUrlListCacheEntries(newSelection);
    return this.http.get<Array<CacheEntry>>(urlCacheView).toPromise().then((result: Array<CacheEntry>) => {
      const newRows:CacheEntry[] = [];
      if (result) {
        for (let cacheEntry of result) {
          newRows.push(new CacheEntry(cacheEntry.key, cacheEntry.value));
        }
        newRows.sort((a, b) => (a.key > b.key) ? 1 : ((b.key > a.key) ? -1 : 0))
        this.populateCacheEntryGrid(newRows);
      }
      return true;
    },
    (reason) => {
      this.alertService.error('Could not load cache entries for this selection (Reason: ' + reason.statusText + ')');
      this.selectedCache = oldSelection;
      return false;
    });
  }

  async onEvictCacheEntry(entry: CacheEntry) {
    const yes = await this.confirmEvictEntryDialog(this.selectedCache, entry);
    if (yes) {
      let urlEvictCacheEntry = this.getUrlEvictCacheEntry(this.selectedCache, entry);
      const result = await this.http.delete<Array<string>>(urlEvictCacheEntry).toPromise().then((result) => {
          this.removeFromEntryGrid(entry);
          this.alertService.success('The entry was successfully evicted from the cache');
          return true;
        },
        (reason: HttpErrorResponse) => {
          this.alertService.error('Could not evict cache entry (Reason: ' + reason.statusText + ')');
          return false;
        });
    }
  }

  onFilterCaches(value: string) {
    this.filteredCaches = this.caches.filter(function (d) {
      return d.name.toLowerCase().indexOf(value) !== -1 || !value;
    });
  }

  async onEvictCurrentCache() {
    const yes = await this.confirmEvictCurrentCacheDialog();
    if (yes) {
      let urlEvictCurrentCache = this.getUrlEvictCurrentCache(this.selectedCache);
      const result = await this.http.delete<Array<string>>(urlEvictCurrentCache).toPromise().then((result) => {
          this.alertService.success('Cache successfully evicted');
          this.onSelectCache(this.selectedCache, undefined);
          return true;
        },
        (reason: HttpErrorResponse) => {
          this.alertService.error('Could not evict cache (Reason: ' + reason.statusText + ')');
          this.onSelectCache(this.selectedCache, undefined);
          return false;
        });
      return;
    }
  }

  async onEvictAllCaches() {
    const yes = await this.confirmEvictAllCachesDialog();
    if (yes) {
      let urlEvictAllCaches = this.getUrlEvictAllCaches();
      const result = await this.http.delete<Array<string>>(urlEvictAllCaches).toPromise().then((result) => {
          this.alertService.success('All caches were successfully evicted');
          this.onSelectCache(this.selectedCache, undefined);
          return true;
        },
        (reason: HttpErrorResponse) => {
          this.alertService.error('Could not evict caches (Reason: ' + reason.statusText + ')');
          this.onSelectCache(this.selectedCache, undefined);
          return false;
        });
      return;
    }
  }

  async onEvictTechnicalCaches() {
    const yes = await this.confirmEvictTechnicalCacheDialog();
    if (yes) {
      let urlEvictTechnicalCaches = this.getUrlEvictTechnicalCaches();
      const result = await this.http.delete<Array<string>>(urlEvictTechnicalCaches).toPromise().then((result) => {
          this.alertService.success('The technical cache was successfully evicted');
          return true;
        },
        (reason: HttpErrorResponse) => {
          this.alertService.error('Could not evict the technical cache (Reason: ' + reason.statusText + ')');
          return false;
        }).then(() => this.onSelectCache(this.selectedCache, undefined));
      return;
    }
  }

  ngAfterViewChecked() {
    this.changeDetector.detectChanges();
  }

  private populateCacheEntryGrid(newRows: CacheEntry[]) {
    this.cacheEntries = newRows;
    super.rows = newRows;
    super.count = newRows.length;
  }

  private removeFromEntryGrid(entry: CacheEntry) {
    let newRows = this.cacheEntries.filter((value: CacheEntry) => value !== entry);
    this.populateCacheEntryGrid(newRows);
  }

  //url builders
  getUrlListCaches() {
    return CacheManagementComponent.CACHE_RESOURCE_URL + '/caches/names';
  }

  getUrlListCacheEntries(cache: Cache) {
    return CacheManagementComponent.CACHE_RESOURCE_URL + '/caches/' + encodeURIComponent(cache.name);
  }

  getUrlEvictCacheEntry(cache: Cache, entry: CacheEntry) {
    return CacheManagementComponent.CACHE_RESOURCE_URL + '/caches/' + encodeURIComponent(cache.name) + '/' + encodeURIComponent(entry.key);
  }

  getUrlEvictCurrentCache(cache: Cache) {
    return CacheManagementComponent.CACHE_RESOURCE_URL + '/' + encodeURIComponent(cache.name);
  }

  getUrlEvictAllCaches() {
    return CacheManagementComponent.CACHE_RESOURCE_URL;
  }

  getUrlEvictTechnicalCaches() {
    return CacheManagementComponent.CACHE_RESOURCE_URL + '/2LCache';
  }

  // confirmation dialogs
  private confirmEvictCurrentCacheDialog(): Promise<boolean> {
    return this.dialogsService.openYesNoDialogDialog({
      data: {
        title: 'Are you sure you want to evict the cache [' + this.selectedCache.name + ']?'
      }
    });
  }

  private confirmEvictAllCachesDialog(): Promise<boolean> {
    return this.dialogsService.openYesNoDialogDialog({
      data: {
        title: 'Are you sure you want to evict the contents of all caches?'
      }
    });
  }

  private confirmEvictTechnicalCacheDialog(): Promise<boolean> {
    return this.dialogsService.openYesNoDialogDialog({
      data: {
        title: 'Are you sure you want to evict the contents of the Second Level Cache?'
      }
    });
  }

  private confirmEvictEntryDialog(cache: Cache, entry: CacheEntry): Promise<boolean> {
    return this.dialogsService.openYesNoDialogDialog({
      data: {
        title: 'Are you sure you want to evict from the cache [' + this.selectedCache.name + '] the entry with the key [' + entry.key + ']?'
      }
    });
  }

}
