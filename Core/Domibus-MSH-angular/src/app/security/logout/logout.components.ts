import {Component} from "@angular/core";
import {SecurityService} from "../security.service";
import {SessionService} from "../session.service";
import {SecurityEventService} from "../security.event.service";

@Component({
  templateUrl: 'logout.component.html',
  styleUrls: ['./logout.component.css']
})

export class LogoutAuthExtProviderComponent {

  constructor(private securityService: SecurityService,
              private sessionService: SessionService,
              private securityEventService: SecurityEventService) {
  }

  ngOnInit() {
    this.logout();
  }

  logout() {
    console.log('Forcing logout');
    this.securityEventService.onLogoutSuccessEvent().subscribe(data => {
        this.sessionService.setManuallyLoggedOutInThisTab();
      });
    this.securityService.logout();
  }

  login_again(): void {
    // When external auth provider is used, we rely on the webserver serving the pages for authentication;
    // so we need to request the page from the server, and we achieve this by changing the window.location
    // (simply using the router to navigate to the login page/other page will not trigger the authentication)

    console.log(`Logging in again ...`);
    let newurl = window.location.protocol + "//" + window.location.host + window.location.pathname;
    newurl = newurl.replace(/\/console\/logout\/?$/, ''); // replace "console/logout" only at the end of the path
    newurl = newurl + '/sso/login/cas';

    console.log(`Redirecting from ${window.location.href} to ${newurl} ...`)
    window.location.href = newurl;
  }

}
