/**
 * @author Thomas Dussart
 * @since 3.3
 */
export class TrustStoreEntry {
  name: string
  subject: string;
  issuer: string;
  validFrom: string;
  validUntil: string;
  isExpired: boolean;
  isAboutToExpire: boolean;
  certificateExpiryAlertDays: number;
  fingerprints: string;
}

