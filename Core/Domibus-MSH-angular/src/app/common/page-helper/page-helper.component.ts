import {Component, OnInit} from '@angular/core';
import {ResolveEnd, Router} from '@angular/router';
import {DomibusInfoService} from '../appinfo/domibusinfo.service';
import {isNullOrUndefined} from '@swimlane/ngx-datatable';

@Component({
  selector: 'page-helper',
  templateUrl: './page-helper.component.html',
  styleUrls: ['./page-helper.component.css']
})
export class PageHelperComponent implements OnInit {

  pageName: string;
  helpPages: Map<String, String> = new Map<String, String>();
  activateHelp = false;

  constructor(private router: Router, private domibusInfoService: DomibusInfoService) {
  }

  async ngOnInit() {
    try {
      await this.setHelpPages();
    } catch (ex) {
      // retrieving the domibus info may fail if the session is invalid (expired, logged out in a different tab, invalidated server-side, etc.)
      if (ex.status == 403) {
        console.log('Invalid session.');
        return;
      } else {
        throw ex;
      }
    }

    this.router.events.subscribe(event => this.processRouteChange(event));
  }

  private processRouteChange(event) {
    if (event instanceof ResolveEnd) {
      const url = event.url.split('?')[0];
      const page = this.helpPages.get(url);

      if (isNullOrUndefined(page)) {
        this.activateHelp = false;
      } else {
        this.activateHelp = true;
        this.pageName = page.toString();
      }
    }
  }

  private async setHelpPages() {
    const domibusInfo = await this.domibusInfoService.getDomibusInfo();
    const docsVersion = domibusInfo.upstreamVersionNumber.replace(/^(\d+\.\d+)\.0$/, '$1');
    const MAIN_HELP_PAGE = `https://docs.edelivery.tech.ec.europa.eu/domibus/${docsVersion}/#admin_console`;

    const routes = this.router.config;
    routes.forEach(route => {
      if (route.data && route.data.helpPage) {
        // TODO EDELIVERY-16123 Specific help page for Admin Console features
        // this.helpPages.set('/' + route.path, MAIN_HELP_PAGE + '_' + route.data.helpPage);
        this.helpPages.set('/' + route.path, MAIN_HELP_PAGE);
      }
    })
  }

  openHelpDialog() {
    window.open(this.pageName, '_blank');
  }

}
