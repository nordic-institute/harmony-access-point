import {Component, EventEmitter, Input, OnChanges, Output, SimpleChanges} from '@angular/core';
import {AlertService} from '../alert/alert.service';

@Component({
  selector: 'app-column-picker',
  templateUrl: './column-picker.component.html',
  styleUrls: ['./column-picker.component.css']
})
export class ColumnPickerComponent implements OnChanges {

  columnSelection: boolean;

  @Input()
  allColumns = [];

  @Input()
  selectedColumns = [];

  @Output()
  onSelectedColumnsChanged = new EventEmitter<Array<any>>();

  constructor(private alertService: AlertService) {
  }

  ngOnChanges(changes: SimpleChanges) {
    this.allColumns.forEach(col => col.isSelected = this.isChecked(col));
  }

  toggleColumnSelection() {
    this.columnSelection = !this.columnSelection;
    this.alertService.clearAlert();
  }

  /*
  * Note: if an 'Actions' column exists, it will be the last one of the array
  * */
  toggle(column) {
    window.setTimeout(() => {
      this.selectedColumns = this.allColumns.filter(col => col.isSelected);
      this.onSelectedColumnsChanged.emit(this.selectedColumns);
    });
    this.alertService.clearAlert();
  }

  selectAllColumns() {
    this.selectedColumns = [...this.allColumns];
    this.onSelectedColumnsChanged.emit(this.selectedColumns);
    this.alertService.clearAlert();
  }

  selectNoColumns() {
    this.selectedColumns = [];
    this.onSelectedColumnsChanged.emit(this.selectedColumns);
    this.alertService.clearAlert();
  }

  isChecked(col) {
    const isChecked = this.selectedColumns.find(c => c.name === col.name) != null;
    return isChecked;
  }
}
