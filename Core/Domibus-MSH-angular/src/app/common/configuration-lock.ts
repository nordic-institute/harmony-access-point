/**
 * The single home of the wording shown when a value cannot be changed through the console.
 *
 * The server answers a refusal with structured fields and no text, so every sentence an operator
 * reads about a lock is composed here. The reason depends on what governs the value: a declaration
 * in the deployment environment, named by its channel and variable, or the deployment's ownership
 * of a setting that is never editable here. What the operator can do about it depends on what is
 * locked, so it is keyed by subject: removing a variable hands an editable property back to the
 * console, but on a store password it leaves the value nowhere and stops the service from starting,
 * and a deployment-owned setting stays where the deployment configures it.
 */

/** The structured fields the server sends, both on a locked row and on a refused write. */
export interface ConfigurationLock {
  lockedByChannel: string;
  lockedByVariable: string;
  /** DECLARED, DEPLOYMENT_ONLY or PLATFORM_RESOURCE. A property row carries it as lockReason. */
  reason: string;
  /** The permanent restriction, DEPLOYMENT_ONLY or CUSTODY, null when nothing but the declaration locks it. */
  editRefusedReason?: string;
}

/** The structured fields the server sends when the delivery medium itself refuses the write. */
export interface ImmutableDelivery {
  store: string;
  path: string;
  deliveryShape: string;
}

/** What the operator was doing, which decides the way out offered to them. */
export type LockedSubject = 'editableProperty' | 'readOnlyProperty' | 'storeUpload';

/** The checkbox label exactly as the store upload dialog shows it. */
const KEEP_STORE_PROPERTIES = 'Upload without "Allow Changing Disk Store Properties" to replace the contents';

/**
 * The sentence for a lock. The property name is passed by the callers that have one, because the
 * way out of a platform-governed credential names the channel that credential travels through.
 */
export function configurationLockMessage(lock: ConfigurationLock, subject: LockedSubject, propertyName?: string): string {
  const wayOut = remediation(lock, subject, propertyName);
  return wayOut ? `${reason(lock, subject)} ${wayOut}` : reason(lock, subject);
}

/**
 * The refusal the server answered with, or null when the failure is anything else. A deployment-owned
 * setting is refused with a reason and no governing channel, so the reason alone recognizes it.
 */
export function configurationLockRefusal(error: any): ConfigurationLock | null {
  const isRefusal = error && error.status === 409 && error.error
    && (!!error.error.lockedByChannel || !!error.error.reason);
  return isRefusal ? error.error : null;
}

/** The property the server refused to change because the application holds custody of it, or null. */
export function custodyRefusal(error: any): string | null {
  const isRefusal = error && error.status === 409 && error.error && !!error.error.propertyUnderCustody;
  return isRefusal ? error.error.propertyUnderCustody : null;
}

/** Why a store password cannot be changed as a plain value: the store beside it is what changes. */
export function custodyMessage(): string {
  return 'This password opens a store the application holds custody of.'
    + ' Change it by uploading the store, not here.';
}

/** The refusal a delivery medium raised, or null when the failure is anything else. */
export function immutableDeliveryRefusal(error: any): ImmutableDelivery | null {
  const isRefusal = error && error.status === 409 && error.error && !!error.error.deliveryShape;
  return isRefusal ? error.error : null;
}

/**
 * What an operator can do about a store the deployment delivers whole. The two shapes differ in
 * what is possible, not only in why: a read-only delivery leaves nothing to do on the platform's
 * side, while a single-file mount can be re-delivered in a shape the platform can replace.
 */
export function immutableDeliveryMessage(refusal: ImmutableDelivery): string {
  switch (refusal.deliveryShape) {
    case 'READ_ONLY_DELIVERY':
      return 'This store is delivered read-only by the deployment. Changes made here cannot be written to it.';
    case 'SINGLE_FILE_MOUNT':
      return 'This store is delivered as a single-file mount that cannot be replaced.'
        + ' Deliver it on the data volume or a directory mount to manage it here.';
    default:
      return 'This store is delivered by the deployment in a shape that cannot be changed here.';
  }
}

function deploymentOwned(lock: ConfigurationLock): boolean {
  return lock.reason === 'DEPLOYMENT_ONLY' || lock.editRefusedReason === 'DEPLOYMENT_ONLY';
}

function reason(lock: ConfigurationLock, subject: LockedSubject): string {
  if (deploymentOwned(lock)) {
    return lock.lockedByVariable
      ? `Managed in the deployment configuration, currently through ${lock.lockedByVariable}.`
      : 'Managed in the deployment configuration.';
  }
  switch (lock.lockedByChannel) {
    case 'OPERATOR':
      return `Managed by ${lock.lockedByVariable} in the deployment environment.`;
    case 'LEGACY':
      return `Fed by the deprecated variable ${lock.lockedByVariable}.`;
    case 'RAW':
      return `Managed by the environment variable ${lock.lockedByVariable}.`;
    case 'DERIVED':
      return 'Managed by the platform, which computes or generates this value.';
    case 'PLATFORM':
      return `The platform governs this credential through the connector store at ${lock.lockedByVariable}.`;
    default:
      return 'Managed by the deployment environment.';
  }
}

/**
 * The channel the operator's own credential travels through for a store the connector opens: the
 * PATH variable the server named has a _PASSWORD sibling, and the private key of the connector
 * keystore has a channel of its own.
 */
function platformCredentialChannel(lock: ConfigurationLock, propertyName?: string): string {
  if (propertyName === 'domibus.security.tls.private.password') {
    return 'HARMONY_TLS_KEY_PASSWORD';
  }
  return lock.lockedByVariable.replace(/_PATH$/, '_PASSWORD');
}

/**
 * The way out when the platform governs a credential through the connector's store: the operator's
 * own credential must match the material the connector opens, and the store stays where it is.
 */
function platformResourceRemediation(lock: ConfigurationLock, subject: LockedSubject, propertyName?: string): string {
  switch (subject) {
    case 'editableProperty':
      return `Supply your own credential through ${platformCredentialChannel(lock, propertyName)},`
        + ' matching the material the connector opens.';
    case 'storeUpload':
      return 'The content must stay protected under the credential of the connector store:'
        + ' upload material that opens with it.';
    default:
      return '';
  }
}

/**
 * The way out, which depends on who owns the value. A deployment-owned setting is changed in the
 * deployment, never here, and removing a variable would not change that. Endpoint store passwords
 * under platform custody arrive as PLATFORM. A declared custody value must be changed at its source
 * together with matching material.
 */
function remediation(lock: ConfigurationLock, subject: LockedSubject, propertyName?: string): string {
  if (deploymentOwned(lock)) {
    return 'Change it in the deployment configuration.';
  }
  if (lock.editRefusedReason === 'CUSTODY') {
    return 'Change the value at its source together with a matching store and restart.';
  }
  if (lock.lockedByChannel === 'PLATFORM') {
    return platformResourceRemediation(lock, subject, propertyName);
  }
  switch (subject) {
    case 'editableProperty':
      return 'Remove the variable and restart to change it here.';
    case 'storeUpload':
      return `${KEEP_STORE_PROPERTIES} under the store properties this deployment manages,`
        + ' or change the value at its source together with a matching store and restart.';
    default:
      return '';
  }
}
