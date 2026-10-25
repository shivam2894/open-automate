export type DatasetFormat = 'CSV' | 'TSV' | 'JSON' | 'XLS' | 'XLSX' | 'XML' | 'YAML' | 'YML';

export interface DatasetMetadata {
  id: string;
  datasetId?: string;
  projectId: string;
  name: string;
  fileName?: string;
  format: DatasetFormat | string;
  storagePath?: string;
  relativePath?: string;
  sha256?: string;
  sha256Hash?: string;
  rowCount: number;
  columnCount?: number;
  sizeBytes: number;
  version: number;
  columns: string[];
  createdAt?: string;
  updatedAt?: string;
  createdByUserId?: string;
  updatedByUserId?: string;
  valid?: boolean;
  referencedSuites?: string[];
  errorMessage?: string;
}

export interface DatasetGridResponse {
  id?: string;
  datasetId?: string;
  name: string;
  format: string;
  version: number;
  columns: string[];
  rows: Record<string, string>[];
  totalRows: number;
  page?: number;
  pageSize?: number;
}

export interface DatasetVariableMapping {
  id: string;
  projectId?: string;
  datasetId: string;
  name: string;
  description?: string;
  isDefault: boolean;
  mappings?: Record<string, string>;
  mappingRules?: Record<string, string>;
  rules?: Record<string, string>;
  createdAt?: string;
  updatedAt?: string;
}

export interface CreateMappingRequest {
  name: string;
  description?: string;
  isDefault?: boolean;
  mappings: Record<string, string>;
  mappingRules?: Record<string, string>;
}

export interface SaveDatasetEditsRequest {
  expectedVersion: number;
  columns: string[];
  rows: Record<string, string>[];
}

export interface DatasetUploadResponse {
  valid: boolean;
  id?: string;
  datasetId?: string;
  name?: string;
  fileName?: string;
  storagePath?: string;
  relativePath?: string;
  format: string;
  sizeBytes: number;
  rowCount: number;
  columnCount?: number;
  columns: string[];
  sha256?: string;
  sha256Hash?: string;
  version?: number;
  previewRows?: Record<string, string>[];
  errorMessage?: string;
}
