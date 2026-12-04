import type { SourceReference } from '../types';
import type {
  ApiTokenDefinition,
  AuthenticationFlowStep,
  AuthenticationMechanism,
  AuthorizationRole,
  AuthorizationRule,
  BrowserSecurityExemption,
  EncryptionDefinition,
  NginxRouteRule,
  ProjectIsolationRule,
  SecretDefinition,
  SecurityComponent,
  SecurityControlRow,
  SecurityFinding,
  SecurityTestReference,
  Stage7MetadataCounts,
  ThreatDefinition,
  TrustBoundary,
  WorkerCredentialDefinition,
} from './securityTypes';

const FORBIDDEN_LITERAL_PATTERNS: ReadonlyArray<{ name: string; regex: RegExp }> = [
  { name: 'Private IPv4 literal', regex: /\b(?:10\.\d{1,3}|172\.(?:1[6-9]|2\d|3[01])|192\.168)\.\d{1,3}\.\d{1,3}\b/ },
  { name: 'Raw oat_/owk_ token literal', regex: /\b(?:oat_[ps]_[0-9A-Za-z]{12}_[0-9A-Za-z_-]{43}|owk_sess_[0-9A-Za-z_-]{40,})\b/ },
  { name: 'Literal Basic base64 credential', regex: /Authorization:\s*Basic\s+[A-Za-z0-9+/=]{12,}/i },
];

export interface Stage7ValidationResult {
  valid: boolean;
  errors: string[];
  counts: Stage7MetadataCounts;
}

export function computeStage7MetadataCounts(params: {
  securityComponents: readonly SecurityComponent[];
  trustBoundaries: readonly TrustBoundary[];
  authMechanisms: readonly AuthenticationMechanism[];
  authFlowSteps: readonly AuthenticationFlowStep[];
  roles: readonly AuthorizationRole[];
  authorizationRules: readonly AuthorizationRule[];
  projectIsolationRules: readonly ProjectIsolationRule[];
  apiTokenDefinitions: readonly ApiTokenDefinition[];
  workerSecurityDefinitions: readonly WorkerCredentialDefinition[];
  browserExemptions: readonly BrowserSecurityExemption[];
  nginxRoutes: readonly NginxRouteRule[];
  secretCategories: readonly SecretDefinition[];
  encryptionMechanisms: readonly EncryptionDefinition[];
  securityControls: readonly SecurityControlRow[];
  securityTests: readonly SecurityTestReference[];
  threats: readonly ThreatDefinition[];
  findings: readonly SecurityFinding[];
}): Stage7MetadataCounts {
  const sources = new Set<string>();
  const tests = new Set<string>();

  const addRef = (r?: SourceReference) => {
    if (r) sources.add(`${r.path}#${r.symbol ?? ''}`);
  };

  for (const c of params.securityComponents) c.sourceRefs.forEach(addRef);
  for (const tb of params.trustBoundaries) tb.sourceRefs.forEach(addRef);
  for (const m of params.authMechanisms) {
    m.sourceRefs.forEach(addRef);
    m.testRefs.forEach((t) => tests.add(t.path));
  }
  for (const s of params.authFlowSteps) addRef(s.sourceRef);
  for (const r of params.roles) {
    r.sourceRefs.forEach(addRef);
    r.testRefs.forEach((t) => tests.add(t.path));
  }
  for (const ar of params.authorizationRules) addRef(ar.sourceRef);
  for (const pi of params.projectIsolationRules) {
    addRef(pi.sourceRef);
    tests.add(pi.testRef.path);
  }
  for (const at of params.apiTokenDefinitions) {
    at.sourceRefs.forEach(addRef);
    at.testRefs.forEach((t) => tests.add(t.path));
  }
  for (const ws of params.workerSecurityDefinitions) {
    ws.sourceRefs.forEach(addRef);
    ws.testRefs.forEach((t) => tests.add(t.path));
  }
  for (const be of params.browserExemptions) {
    addRef(be.sourceRef);
    if (be.testRef) tests.add(be.testRef.path);
  }
  for (const nr of params.nginxRoutes) addRef(nr.sourceRef);
  for (const sc of params.secretCategories) sc.sourceRefs.forEach(addRef);
  for (const enc of params.encryptionMechanisms) {
    enc.sourceRefs.forEach(addRef);
    enc.testRefs.forEach((t) => tests.add(t.path));
  }
  for (const ctrl of params.securityControls) {
    addRef(ctrl.sourceRef);
    if (ctrl.testRef) tests.add(ctrl.testRef.path);
  }
  for (const st of params.securityTests) tests.add(st.testRef.path);
  for (const th of params.threats) {
    th.sourceRefs.forEach(addRef);
    th.testRefs.forEach((t) => tests.add(t.path));
  }
  for (const f of params.findings) {
    f.sourceRefs.forEach(addRef);
    f.testRefs.forEach((t) => tests.add(t.path));
  }

  return {
    securityComponents: params.securityComponents.length,
    trustBoundaries: params.trustBoundaries.length,
    authMechanisms: params.authMechanisms.length,
    authFlowSteps: params.authFlowSteps.length,
    roles: params.roles.length,
    authorizationRules: params.authorizationRules.length,
    projectIsolationRules: params.projectIsolationRules.length,
    apiTokenDefinitions: params.apiTokenDefinitions.length,
    workerSecurityDefinitions: params.workerSecurityDefinitions.length,
    browserExemptions: params.browserExemptions.length,
    nginxRoutes: params.nginxRoutes.length,
    secretCategories: params.secretCategories.length,
    encryptionMechanisms: params.encryptionMechanisms.length,
    securityControls: params.securityControls.length,
    securityTests: params.securityTests.length,
    threats: params.threats.length,
    findings: params.findings.length,
    uniqueSourceRefs: sources.size,
    uniqueTestRefs: tests.size,
  };
}

export function validateStage7Metadata(params: {
  securityComponents: readonly SecurityComponent[];
  trustBoundaries: readonly TrustBoundary[];
  authMechanisms: readonly AuthenticationMechanism[];
  authFlowSteps: readonly AuthenticationFlowStep[];
  roles: readonly AuthorizationRole[];
  authorizationRules: readonly AuthorizationRule[];
  projectIsolationRules: readonly ProjectIsolationRule[];
  apiTokenDefinitions: readonly ApiTokenDefinition[];
  workerSecurityDefinitions: readonly WorkerCredentialDefinition[];
  browserExemptions: readonly BrowserSecurityExemption[];
  nginxRoutes: readonly NginxRouteRule[];
  secretCategories: readonly SecretDefinition[];
  encryptionMechanisms: readonly EncryptionDefinition[];
  securityControls: readonly SecurityControlRow[];
  securityTests: readonly SecurityTestReference[];
  threats: readonly ThreatDefinition[];
  findings: readonly SecurityFinding[];
}): Stage7ValidationResult {
  const errors: string[] = [];

  const checkUniqueIds = (label: string, items: ReadonlyArray<{ id: string }>) => {
    const seen = new Set<string>();
    for (const item of items) {
      if (seen.has(item.id)) errors.push(`Duplicate ${label} id '${item.id}'`);
      seen.add(item.id);
    }
    return seen;
  };

  const compIds = checkUniqueIds('SecurityComponent', params.securityComponents);
  const tbIds = checkUniqueIds('TrustBoundary', params.trustBoundaries);
  checkUniqueIds('AuthenticationMechanism', params.authMechanisms);
  checkUniqueIds('AuthorizationRole', params.roles);
  checkUniqueIds('AuthorizationRule', params.authorizationRules);
  checkUniqueIds('ProjectIsolationRule', params.projectIsolationRules);
  checkUniqueIds('ApiTokenDefinition', params.apiTokenDefinitions);
  checkUniqueIds('WorkerCredentialDefinition', params.workerSecurityDefinitions);
  checkUniqueIds('BrowserSecurityExemption', params.browserExemptions);
  checkUniqueIds('NginxRouteRule', params.nginxRoutes);
  checkUniqueIds('SecretDefinition', params.secretCategories);
  checkUniqueIds('EncryptionDefinition', params.encryptionMechanisms);
  checkUniqueIds('SecurityControlRow', params.securityControls);
  checkUniqueIds('SecurityTestReference', params.securityTests);
  checkUniqueIds('ThreatDefinition', params.threats);
  checkUniqueIds('SecurityFinding', params.findings);

  for (const tb of params.trustBoundaries) {
    if (!compIds.has(tb.fromComponentId)) {
      errors.push(`TrustBoundary '${tb.id}': unknown fromComponentId '${tb.fromComponentId}'`);
    }
    if (!compIds.has(tb.toComponentId)) {
      errors.push(`TrustBoundary '${tb.id}': unknown toComponentId '${tb.toComponentId}'`);
    }
  }

  for (const th of params.threats) {
    if (!tbIds.has(th.trustBoundaryId)) {
      errors.push(`Threat '${th.id}': unknown trustBoundaryId '${th.trustBoundaryId}'`);
    }
  }

  // Ensure no real secrets, raw tokens, or private IP literals leak into Stage 7 metadata
  const serialized = JSON.stringify(params);
  for (const pat of FORBIDDEN_LITERAL_PATTERNS) {
    if (pat.regex.test(serialized)) {
      errors.push(`Stage 7 metadata contains forbidden literal (${pat.name})`);
    }
  }

  return {
    valid: errors.length === 0,
    errors,
    counts: computeStage7MetadataCounts(params),
  };
}
