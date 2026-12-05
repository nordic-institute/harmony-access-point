/**
 * @author Thomas Dussart, Ion Perpegel
 * @since 4.0
 * <p>
 * DTO class holding party information
 */
export class PartyResponseRo {

  entityId: number;

  identifiers: Array<IdentifierRo>; //NOSONAR

  name: string;

  dynamic: boolean;

  endpoint: string;

  processes;

  joinedIdentifiers: string;

  joinedProcesses: string;

  processesWithPartyAsInitiator: Array<ProcessRo>;

  processesWithPartyAsResponder: Array<ProcessRo>;

  certificate: CertificateRo;

  certificateContent: string;

  securityProfile: string;
}

export class IdentifierRo {

  entityId: number;

  partyId: string;

  partyIdType: PartyIdTypeRo;

}

export class PartyIdTypeRo {

  name: string;

  value: string;

}

export class ProcessRo {

  entityId: number;

  name: string;

}

export class ProcessInfoRo {

  name: string;

  isInitiator: boolean;

  isResponder: boolean;
}

export class PartyFilteredResult {
  data: PartyResponseRo[];

  allData: PartyResponseRo[];
}

export class CertificateRo {

  subject: string;

  validFrom: Date;

  validUntil: Date;

  issuer: string;

  fingerprints: string;
}
