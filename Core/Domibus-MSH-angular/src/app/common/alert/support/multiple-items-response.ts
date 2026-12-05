/**
 * @author Ion Perpegel
 * @since 4.2
 *
 * An interface for the list
 * */
export interface ValidationResponseRO {
  message: string;
  issues: ValidationIssue[];
}

export interface ValidationIssue {
  message: string;
  level: string;
}

export interface ErrorRO {
  message: string;
}

export function instanceOfvalidationIssuesResponse(object: any): object is ValidationResponseRO {
  if (typeof object == 'string') return false;
  return 'message' in object && 'issues' in object && Array.isArray(object.issues);
}

export function instanceOfErrorRO(object: any): object is ErrorRO {
  if (typeof object == 'string') return false;
  return 'message' in object;
}
