import React, { useState, useEffect } from 'react';
import {
  Database,
  Upload,
  Trash2,
  Table,
  Link2,
  Download,
  Search,
  Filter,
  RefreshCw,
  AlertCircle,
  AlertTriangle,
  CheckCircle2,
  X,
  FileSpreadsheet,
} from 'lucide-react';
import { api } from '../../api/client';
import { DatasetMetadata } from '../../types';
import { DatasetImportModal } from './DatasetImportModal';
import { DatasetGridEditor } from './DatasetGridEditor';
import { DatasetMappingModal } from './DatasetMappingModal';
import { ds, TopCardHighlight } from '../../styles/design-system';

interface DatasetManagementSectionProps {
  projectId: string;
}

const FORMAT_BADGES: Record<string, string> = {
  CSV: 'bg-emerald-500/10 text-emerald-400 border-emerald-500/30',
  TSV: 'bg-teal-500/10 text-teal-400 border-teal-500/30',
  JSON: 'bg-amber-500/10 text-amber-400 border-amber-500/30',
  XLSX: 'bg-green-500/10 text-green-400 border-green-500/30',
  XLS: 'bg-lime-500/10 text-lime-400 border-lime-500/30',
  XML: 'bg-indigo-500/10 text-indigo-400 border-indigo-500/30',
  YAML: 'bg-purple-500/10 text-purple-400 border-purple-500/30',
  YML: 'bg-purple-500/10 text-purple-400 border-purple-500/30',
};

export const DatasetManagementSection: React.FC<DatasetManagementSectionProps> = ({ projectId }) => {
  const [datasets, setDatasets] = useState<DatasetMetadata[]>([]);
  const [isLoading, setIsLoading] = useState<boolean>(true);
  const [error, setError] = useState<string | null>(null);
  const [successMessage, setSuccessMessage] = useState<string | null>(null);

  // Filters
  const [searchQuery, setSearchQuery] = useState<string>('');
  const [formatFilter, setFormatFilter] = useState<string>('ALL');

  // Modals
  const [isImportModalOpen, setIsImportModalOpen] = useState<boolean>(false);
  const [gridEditingDatasetId, setGridEditingDatasetId] = useState<string | null>(null);
  const [mappingDataset, setMappingDataset] = useState<DatasetMetadata | null>(null);
  const [deleteConfirmDataset, setDeleteConfirmDataset] = useState<DatasetMetadata | null>(null);
  const [isDeleting, setIsDeleting] = useState<boolean>(false);

  const fetchDatasets = async () => {
    setIsLoading(true);
    setError(null);
    try {
      const data = await api.listDatasets(projectId);
      setDatasets(data);
    } catch (err: any) {
      setError(err.apiError?.message || err.message || 'Failed to load project datasets');
    } finally {
      setIsLoading(false);
    }
  };

  useEffect(() => {
    fetchDatasets();
  }, [projectId]);

  const handleDownload = async (dataset: DatasetMetadata) => {
    try {
      const blob = await api.downloadDataset(projectId, dataset.id);
      const url = window.URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = dataset.name;
      document.body.appendChild(a);
      a.click();
      window.URL.revokeObjectURL(url);
      document.body.removeChild(a);
    } catch (err: any) {
      setError('Download failed: ' + (err.message || 'Unknown error'));
    }
  };

  const handleDelete = async () => {
    if (!deleteConfirmDataset) return;
    setIsDeleting(true);
    setError(null);
    try {
      await api.deleteDataset(projectId, deleteConfirmDataset.id);
      setSuccessMessage(`Dataset '${deleteConfirmDataset.name}' deleted successfully.`);
      setDeleteConfirmDataset(null);
      await fetchDatasets();
    } catch (err: any) {
      if (err.status === 409 || err.apiError?.status === 409) {
        setError(
          err.apiError?.message ||
            `Cannot delete dataset '${deleteConfirmDataset.name}': it is currently in use by an active suite execution.`
        );
      } else {
        setError(err.apiError?.message || err.message || 'Failed to delete dataset');
      }
      setDeleteConfirmDataset(null);
    } finally {
      setIsDeleting(false);
    }
  };

  const filteredDatasets = datasets.filter((ds) => {
    const dsName = ds.name || (ds as any).fileName || '';
    const dsFormat = ds.format || '';
    const matchesSearch =
      dsName.toLowerCase().includes(searchQuery.toLowerCase()) ||
      (ds.columns && ds.columns.some((c) => c && c.toLowerCase().includes(searchQuery.toLowerCase())));
    const matchesFormat =
      formatFilter === 'ALL' ||
      dsFormat.toUpperCase() === formatFilter ||
      (formatFilter === 'YAML' && (dsFormat.toUpperCase() === 'YAML' || dsFormat.toUpperCase() === 'YML'));
    return matchesSearch && matchesFormat;
  });

  return (
    <div className="flex-1 flex flex-col h-full bg-background text-foreground overflow-hidden">
      {/* Top Banner / Actions Header */}
      <div className="px-8 py-6 border-b border-border/80 bg-card/60 backdrop-blur-md">
        <div className="flex items-center justify-between">
          <div>
            <div className="flex items-center gap-3">
              <div className="p-2.5 rounded-xl bg-primary/10 text-primary border border-primary/20 shadow-[0_0_15px_-3px_var(--glow-primary)]">
                <Database className="w-6 h-6" />
              </div>
              <div>
                <h1 className="text-xl font-bold text-foreground tracking-tight">Centralized Data Manager</h1>
                <p className="text-xs text-muted-foreground mt-0.5">
                  Manage tabular test datasets, column schemas, variable mapping profiles, and grid data
                </p>
              </div>
            </div>
          </div>

          <div className="flex items-center gap-3">
            <button
              onClick={fetchDatasets}
              disabled={isLoading}
              className="p-2 text-muted-foreground hover:text-foreground rounded-lg bg-card hover:bg-card/80 transition-colors border border-border"
              title="Refresh Datasets"
            >
              <RefreshCw className={`w-4 h-4 ${isLoading ? 'animate-spin' : ''}`} />
            </button>
            <button
              onClick={() => setIsImportModalOpen(true)}
              className={ds.button.primary}
            >
              <Upload className="w-4 h-4" />
              <span>Import Dataset</span>
            </button>
          </div>
        </div>

        {/* Filter & Search Bar */}
        <div className="flex flex-wrap items-center gap-4 mt-6">
          <div className="relative flex-1 min-w-[240px]">
            <Search className="w-4 h-4 text-muted-foreground absolute left-3 top-1/2 -translate-y-1/2" />
            <input
              type="text"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder="Search datasets by name or column..."
              className={`w-full pl-9 ${ds.input.search}`}
            />
          </div>

          <div className="flex items-center gap-2">
            <Filter className="w-3.5 h-3.5 text-muted-foreground" />
            <select
              value={formatFilter}
              onChange={(e) => setFormatFilter(e.target.value)}
              className={ds.input.select}
            >
              <option value="ALL">All Formats</option>
              <option value="CSV">CSV</option>
              <option value="TSV">TSV</option>
              <option value="JSON">JSON</option>
              <option value="XLSX">XLSX</option>
              <option value="XLS">XLS</option>
              <option value="XML">XML</option>
              <option value="YAML">YAML / YML</option>
            </select>
          </div>
        </div>
      </div>

      {/* Messages */}
      {error && (
        <div className="flex items-center justify-between px-8 py-2.5 bg-destructive/10 border-b border-destructive/30 text-destructive text-xs">
          <div className="flex items-center gap-2">
            <AlertCircle className="w-4 h-4 shrink-0 text-destructive" />
            <span>{error}</span>
          </div>
          <button onClick={() => setError(null)} className="text-destructive hover:text-foreground">
            <X className="w-4 h-4" />
          </button>
        </div>
      )}
      {successMessage && (
        <div className="flex items-center justify-between px-8 py-2.5 bg-emerald-500/10 border-b border-emerald-500/30 text-emerald-400 text-xs">
          <div className="flex items-center gap-2">
            <CheckCircle2 className="w-4 h-4 shrink-0 text-emerald-400" />
            <span>{successMessage}</span>
          </div>
          <button onClick={() => setSuccessMessage(null)} className="text-emerald-400 hover:text-foreground">
            <X className="w-4 h-4" />
          </button>
        </div>
      )}

      {/* Main Content Area */}
      <div className="flex-1 overflow-auto p-8">
        {isLoading && datasets.length === 0 ? (
          <div className="flex flex-col items-center justify-center h-64 text-muted-foreground gap-3">
            <RefreshCw className="w-8 h-8 animate-spin text-primary" />
            <p className="text-sm font-mono">Loading dataset catalog...</p>
          </div>
        ) : filteredDatasets.length === 0 ? (
          <div className="flex flex-col items-center justify-center h-64 border border-dashed border-border rounded-2xl p-8 text-center bg-card/40 backdrop-blur-sm">
            <FileSpreadsheet className="w-12 h-12 text-muted-foreground/50 mb-3" />
            <h3 className="text-base font-semibold text-foreground">No Datasets Found</h3>
            <p className="text-xs text-muted-foreground max-w-sm mt-1 mb-4">
              {searchQuery || formatFilter !== 'ALL'
                ? 'No datasets match your active search or filter criteria.'
                : 'Upload CSV, TSV, JSON, Excel, XML, or YAML datasets to enable data-driven test suites.'}
            </p>
            <button
              onClick={() => setIsImportModalOpen(true)}
              className={ds.button.primary}
            >
              <Upload className="w-3.5 h-3.5" />
              <span>Import Dataset</span>
            </button>
          </div>
        ) : (
          <div className={`p-0 overflow-hidden ${ds.card.base}`}>
            <TopCardHighlight />
            <table className="w-full text-left border-collapse">
              <thead>
                <tr className="bg-muted/30 border-b border-border text-[11px] font-mono font-semibold text-muted-foreground uppercase tracking-wider">
                  <th className="px-6 py-3.5">Name</th>
                  <th className="px-4 py-3.5">Format</th>
                  <th className="px-4 py-3.5">Rows</th>
                  <th className="px-4 py-3.5">Columns</th>
                  <th className="px-4 py-3.5">Version</th>
                  <th className="px-4 py-3.5">Size</th>
                  <th className="px-6 py-3.5 text-right">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-border/60 text-xs">
                {filteredDatasets.map((ds) => {
                  const badgeStyle = FORMAT_BADGES[ds.format] || 'bg-card text-muted-foreground border-border';
                  return (
                    <tr key={ds.id} className="hover:bg-card/50 transition-colors group">
                      <td className="px-6 py-4 font-medium text-foreground">
                        <div className="flex items-center gap-2.5">
                          <FileSpreadsheet className="w-4 h-4 text-primary shrink-0" />
                          <div>
                            <span className="font-semibold text-sm">{ds.name}</span>
                            <div className="text-[11px] text-muted-foreground font-mono mt-0.5">
                              {ds.storagePath}
                            </div>
                          </div>
                        </div>
                      </td>
                      <td className="px-4 py-4">
                        <span className={`px-2 py-0.5 rounded-md text-[10px] font-mono font-bold border ${badgeStyle}`}>
                          {ds.format}
                        </span>
                      </td>
                      <td className="px-4 py-4 text-foreground font-mono">
                        {ds.rowCount.toLocaleString()}
                      </td>
                      <td className="px-4 py-4 text-foreground font-mono">
                        {ds.columns?.length || 0}
                      </td>
                      <td className="px-4 py-4">
                        <span className="px-2 py-0.5 rounded-md text-[10px] font-mono font-medium bg-card text-foreground border border-border">
                          v{ds.version}
                        </span>
                      </td>
                      <td className="px-4 py-4 text-muted-foreground font-mono text-[11px]">
                        {(ds.sizeBytes / 1024).toFixed(1)} KB
                      </td>
                      <td className="px-6 py-4 text-right">
                        <div className="flex items-center justify-end gap-1.5 opacity-90 group-hover:opacity-100 transition-opacity">
                          <button
                            onClick={() => setGridEditingDatasetId(ds.id)}
                            className="flex items-center gap-1 px-2.5 py-1 text-xs font-mono font-medium text-primary bg-primary/10 hover:bg-primary/20 border border-primary/30 rounded-lg transition-colors"
                            title="Open Grid Editor"
                          >
                            <Table className="w-3.5 h-3.5" />
                            <span>Grid</span>
                          </button>
                          <button
                            onClick={() => setMappingDataset(ds)}
                            className="flex items-center gap-1 px-2.5 py-1 text-xs font-mono font-medium text-cyan bg-cyan/10 hover:bg-cyan/20 border border-cyan/30 rounded-lg transition-colors"
                            title="Manage Variable Mappings"
                          >
                            <Link2 className="w-3.5 h-3.5" />
                            <span>Mappings</span>
                          </button>
                          <button
                            onClick={() => handleDownload(ds)}
                            className="p-1.5 text-muted-foreground hover:text-foreground rounded-lg hover:bg-card transition-colors"
                            title="Download Dataset"
                          >
                            <Download className="w-4 h-4" />
                          </button>
                          <button
                            onClick={() => setDeleteConfirmDataset(ds)}
                            className="p-1.5 text-muted-foreground hover:text-destructive rounded-lg hover:bg-card transition-colors"
                            title="Delete Dataset"
                          >
                            <Trash2 className="w-4 h-4" />
                          </button>
                        </div>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {/* Import Modal */}
      <DatasetImportModal
        projectId={projectId}
        isOpen={isImportModalOpen}
        onClose={() => setIsImportModalOpen(false)}
        onSuccess={() => {
          fetchDatasets();
          setSuccessMessage('Dataset imported successfully.');
        }}
      />

      {/* Grid Editor (Full Screen) */}
      {gridEditingDatasetId && (
        <DatasetGridEditor
          projectId={projectId}
          datasetId={gridEditingDatasetId}
          onClose={() => setGridEditingDatasetId(null)}
          onSaved={() => fetchDatasets()}
        />
      )}

      {/* Mapping Profile Modal */}
      {mappingDataset && (
        <DatasetMappingModal
          projectId={projectId}
          dataset={mappingDataset}
          isOpen={true}
          onClose={() => setMappingDataset(null)}
        />
      )}

      {/* Delete Confirmation Modal */}
      {deleteConfirmDataset && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/60 backdrop-blur-sm p-4 animate-in fade-in duration-150">
          <div className="relative bg-card/95 backdrop-blur-xl border border-border rounded-2xl shadow-2xl w-full max-w-md p-6 text-foreground overflow-hidden">
            <TopCardHighlight />
            <div className="flex items-center gap-3 text-destructive mb-3">
              <AlertTriangle className="w-6 h-6" />
              <h3 className="text-base font-semibold text-foreground">Delete Dataset</h3>
            </div>
            <p className="text-xs text-muted-foreground leading-relaxed">
              Are you sure you want to delete dataset{' '}
              <span className="font-semibold text-foreground">'{deleteConfirmDataset.name}'</span>?
              This will remove the file from the project repository. Active suite executions referencing it will prevent deletion (409 Conflict).
            </p>
            <div className="flex items-center justify-end gap-3 mt-6">
              <button
                type="button"
                onClick={() => setDeleteConfirmDataset(null)}
                disabled={isDeleting}
                className={ds.button.secondary}
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={handleDelete}
                disabled={isDeleting}
                className={ds.button.destructive}
              >
                {isDeleting ? 'Deleting...' : 'Confirm Delete'}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
