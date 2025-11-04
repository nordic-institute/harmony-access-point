import {Injectable} from '@angular/core';
import {HttpClient} from '@angular/common/http';
import {Observable} from 'rxjs/Observable';
import {PluginUserRO} from './pluginuser';
import {UserState} from '../../user/support/user';
import {UserService} from '../../user/support/user.service';
import {SecurityService} from '../../security/security.service';
import {AlertService} from '../../common/alert/alert.service';
import {DomainService} from '../../security/domain.service';
import { PropertiesService } from 'app/properties/support/properties.service';

@Injectable()
export class PluginUserService {

  static readonly BASE_URL: string = 'rest/internal/admin/plugin/';
  static readonly PLUGIN_USERS_URL: string = PluginUserService.BASE_URL + 'users';
  public static CSV_URL = PluginUserService.BASE_URL + 'csv';

  public static originalUserRequiredMessage = 'Original user field is required!';

  public static certificateIdMessage = 'You should follow the rule CN=[name],O=[name],C=[country code]:[id]';


  readonly ROLE_AP_ADMIN = SecurityService.ROLE_AP_ADMIN;

  constructor(private http: HttpClient, private userService: UserService, private alertService: AlertService,
              private domainService: DomainService, private propertiesService: PropertiesService) {
  }

  createNew(): PluginUserRO {
    const item = new PluginUserRO();
    item.status = UserState[UserState.NEW];
    item.userName = '';
    item.active = true;
    item.suspended = false;
    return item;
  }

  saveUsers(users: PluginUserRO[]): Promise<any> {
    users = users.filter(el => el.status !== UserState[UserState.PERSISTED]);
    return this.http.put(PluginUserService.PLUGIN_USERS_URL, users).toPromise();
  }

  getUserRoles(): Observable<String[]> {
    const isMultiDomain = this.domainService.isMultiDomain();
    if (isMultiDomain) {
      return this.userService.getUserRoles();
    }
    return this.userService.getUserRoles().map(items => items.filter(item => item !== this.ROLE_AP_ADMIN));
  }

  async checkConfiguredCorrectlyForMultitenancy(users: PluginUserRO[]) {
    const isMultiDomain = await this.domainService.isMultiDomain();
    if (isMultiDomain) {
      const usersWithoutDomain = users.filter(user => !user.domain);
      if (usersWithoutDomain.length > 0) {
        const userNames = usersWithoutDomain.map(u => u.userName || u.certificateId).join(', ');
        this.alertService.error(`The following plugin users are not configured correctly for multitenancy: ${userNames}`);
      }
    }
  }

  async getPluginUserCertificatePolicy(): Promise<{pattern: string, validationMessage: string}> {
    const pattern = await this.propertiesService.getPublicProperty('domibus.plugin.certificate.pattern');
    return {
      pattern: pattern?.value,
      validationMessage: PluginUserService.certificateIdMessage, 
    };
  }

}

export class PluginUserSearchCriteria {
  authType: string;
  authRole: string;
  userName: string;
  originalUser: string;
}
