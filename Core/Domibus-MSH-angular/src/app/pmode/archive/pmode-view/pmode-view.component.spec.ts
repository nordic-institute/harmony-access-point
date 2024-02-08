import { ComponentFixture, TestBed, waitForAsync } from '@angular/core/testing';

import { PmodeViewComponent } from './pmode-view.component';

describe('PmodeViewComponent', () => {
  let component: PmodeViewComponent;
  let fixture: ComponentFixture<PmodeViewComponent>;

  beforeEach(waitForAsync(() => {
    TestBed.configureTestingModule({
      declarations: [ PmodeViewComponent ]
    })
    .compileComponents();
  }));

  beforeEach(() => {
    fixture = TestBed.createComponent(PmodeViewComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });
});
