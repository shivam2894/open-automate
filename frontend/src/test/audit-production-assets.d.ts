declare module '*/scripts/audit-production-assets.mjs' {
  export interface AssetAuditMatch {
    classification: 'genuine' | 'false-positive' | 'placeholder' | 'env-var' | 'unresolved';
    ruleId: string;
    file: string;
    line?: number;
    [key: string]: unknown;
  }

  export function scanTextContent(filePath: string, content: string): AssetAuditMatch[];
}
