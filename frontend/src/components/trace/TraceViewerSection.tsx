import React, { useState, useEffect, useRef, useCallback } from 'react';
import {
  Activity,
  Upload,
  Search,
  Trash2,
  Edit2,
  Download,
  AlertTriangle,
  CheckCircle2,
  RefreshCw,
  X,
  FileArchive,
  ArrowUpDown,
  Clock,
  Globe,
  HardDrive,
} from 'lucide-react';
import { api } from '../../api/client';
import { getUserFriendlyError } from '../../utils/errorHandler';
import { ImportedTrace } from '../../types';
import { TraceViewerModal } from '../execution/TraceViewerModal';

interface TraceViewerSectionProps {
  projectId: string;
}

type SortField = 'date' | 'name' | 'size' | 'duration';
type SortOrder = 'asc' | 'desc';

export const TraceViewerSection: React.FC<TraceViewerSectionProps> = ({ projectId }) => {
  const [traces, setTraces] = useState<ImportedTrace[]>([]);
  const [isLoading, setIsLoading] = useState<boolean>(true);
  const [error, setError] = useState<string | null>(null);
  const [successMessage, setSuccessMessage] = useState<string | null>(null);

  // Search & Sorting
  const [searchQuery, setSearchQuery] = useState<string>('');
  const [sortField, setSortField] = useState<SortField>('date');
  const [sortOrder, setSortOrder] = useState<SortOrder>('desc');

  // Upload state
  const fileInputRef = useRef<HTMLInputElement>(null);
  const [isDragging, setIsDragging] = useState<boolean>(false);
  const [selectedFile, setSelectedFile] = useState<File | null>(null);
  const [isUploading, setIsUploading] = useState<boolean>(false);
  const [uploadError, setUploadError] = useState<string | null>(null);
  const [showUploadZone, setShowUploadZone] = useState<boolean>(false);
  const abortControllerRef = useRef<AbortController | null>(null);

  // Viewer Modal State
  const [selectedTraceForViewing, setSelectedTraceForViewing] = useState<ImportedTrace | null>(null);

  // Rename Modal State
  const [renamingTrace, setRenamingTrace] = useState<ImportedTrace | null>(null);
  const [newName, setNewName] = useState<string>('');
  const [isRenaming, setIsRenaming] = useState<boolean>(false);

  // Delete Confirmation State
  const [deletingTrace, setDeletingTrace] = useState<ImportedTrace | null>(null);
  const [isDeleting, setIsDeleting] = useState<boolean>(false);

  const fetchTraces = useCallback(async () => {
    setIsLoading(true);
    setError(null);
    try {
      const data = await api.listImportedTraces(projectId);
      setTraces(data);
    } catch (err: unknown) {
      setError(getUserFriendlyError(err, 'Unable to load imported traces. Please try again.', 'TraceViewerSection.fetchTraces'));
    } finally {
      setIsLoading(false);
    }
  }, [projectId]);

  useEffect(() => {
    fetchTraces();
  }, [fetchTraces]);

  // Handle Drag & Drop
  const handleDragOver = (e: React.DragEvent) => {
    e.preventDefault();
    e.stopPropagation();
    setIsDragging(true);
  };

  const handleDragLeave = (e: React.DragEvent) => {
    e.preventDefault();
    e.stopPropagation();
    setIsDragging(false);
  };

  const validateAndSelectFile = (file: File) => {
    setUploadError(null);
    if (!file.name.toLowerCase().endsWith('.zip')) {
      setUploadError('Only .zip Playwright trace archives are supported.');
      return;
    }
    // Max 150 MB
    if (file.size > 150 * 1024 * 1024) {
      setUploadError(`Archive size (${(file.size / (1024 * 1024)).toFixed(1)} MB) exceeds 150 MB limit.`);
      return;
    }
    setSelectedFile(file);
    setShowUploadZone(true);
  };

  const handleDrop = (e: React.DragEvent) => {
    e.preventDefault();
    e.stopPropagation();
    setIsDragging(false);
    if (e.dataTransfer.files && e.dataTransfer.files[0]) {
      validateAndSelectFile(e.dataTransfer.files[0]);
    }
  };

  const handleFileChange = (e: React.ChangeEvent<HTMLInputElement>) => {
    if (e.target.files && e.target.files[0]) {
      validateAndSelectFile(e.target.files[0]);
    }
  };

  // Perform Upload
  const handleUpload = async () => {
    if (!selectedFile) return;
    setIsUploading(true);
    setUploadError(null);
    setSuccessMessage(null);

    try {
      const imported = await api.importTrace(projectId, selectedFile);
      setSuccessMessage(`Trace '${imported.name}' imported successfully.`);
      setSelectedFile(null);
      if (fileInputRef.current) fileInputRef.current.value = '';
      setShowUploadZone(false);
      await fetchTraces();
    } catch (err: unknown) {
      setUploadError(getUserFriendlyError(err, 'Unable to import trace archive. Please check the file and try again.', 'TraceViewerSection.importTrace'));
    } finally {
      setIsUploading(false);
    }
  };

  const cancelUpload = () => {
    if (abortControllerRef.current) {
      abortControllerRef.current.abort();
    }
    setSelectedFile(null);
    if (fileInputRef.current) fileInputRef.current.value = '';
    setIsUploading(false);
    setUploadError(null);
  };

  // Handle Rename
  const handleRename = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!renamingTrace || !newName.trim()) return;

    setIsRenaming(true);
    setError(null);
    try {
      const updated = await api.renameImportedTrace(projectId, renamingTrace.id, newName.trim());
      setTraces((prev) => prev.map((t) => (t.id === updated.id ? updated : t)));
      setSuccessMessage(`Trace renamed to '${updated.name}'`);
      setRenamingTrace(null);
    } catch (err: unknown) {
      setError(getUserFriendlyError(err, 'Unable to rename trace. Please try again.', 'TraceViewerSection.renameTrace'));
    } finally {
      setIsRenaming(false);
    }
  };

  // Handle Delete
  const handleDelete = async () => {
    if (!deletingTrace) return;
    setIsDeleting(true);
    setError(null);
    try {
      await api.deleteImportedTrace(projectId, deletingTrace.id);
      setTraces((prev) => prev.filter((t) => t.id !== deletingTrace.id));
      setSuccessMessage(`Trace '${deletingTrace.name}' deleted.`);
      setDeletingTrace(null);
    } catch (err: unknown) {
      setError(getUserFriendlyError(err, 'Unable to delete trace. Please try again.', 'TraceViewerSection.deleteTrace'));
    } finally {
      setIsDeleting(false);
    }
  };

  // Helpers
  const formatBytes = (bytes: number): string => {
    if (!bytes || bytes === 0) return '0 B';
    const k = 1024;
    const sizes = ['B', 'KB', 'MB', 'GB'];
    const i = Math.floor(Math.log(bytes) / Math.log(k));
    return `${(bytes / Math.pow(k, i)).toFixed(1)} ${sizes[i]}`;
  };

  const formatDuration = (ms?: number): string => {
    if (ms == null || ms < 0) return 'Not available';
    if (ms < 1000) return `${ms}ms`;
    return `${(ms / 1000).toFixed(1)}s`;
  };

  // Filter & Sort
  const filteredTraces = traces.filter((t) => {
    const q = searchQuery.toLowerCase();
    return (
      t.name.toLowerCase().includes(q) ||
      t.originalFilename.toLowerCase().includes(q) ||
      (t.browserName && t.browserName.toLowerCase().includes(q))
    );
  });

  const sortedTraces = [...filteredTraces].sort((a, b) => {
    let diff = 0;
    if (sortField === 'name') {
      diff = a.name.localeCompare(b.name);
    } else if (sortField === 'size') {
      diff = a.sizeBytes - b.sizeBytes;
    } else if (sortField === 'duration') {
      diff = (a.traceDurationMs || 0) - (b.traceDurationMs || 0);
    } else {
      diff = new Date(a.createdAt).getTime() - new Date(b.createdAt).getTime();
    }
    return sortOrder === 'asc' ? diff : -diff;
  });

  const toggleSort = (field: SortField) => {
    if (sortField === field) {
      setSortOrder(sortOrder === 'asc' ? 'desc' : 'asc');
    } else {
      setSortField(field);
      setSortOrder('desc');
    }
  };

  return (
    <div className="space-y-6 animate-fadeIn pb-12">
      {/* Page Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 bg-[var(--surface-card)] p-6 rounded-2xl border border-border/80 backdrop-blur-sm shadow-sm">
        <div>
          <div className="flex items-center gap-3">
            <div className="w-10 h-10 rounded-xl bg-indigo-500/10 border border-indigo-500/20 flex items-center justify-center text-indigo-600 dark:text-indigo-400">
              <Activity className="w-5 h-5" />
            </div>
            <div>
              <h1 className="text-xl font-bold text-foreground tracking-tight">Trace Viewer</h1>
              <p className="text-sm text-muted-foreground">
                Import and inspect Playwright traces from external test runs.
              </p>
            </div>
          </div>
        </div>

        <div className="flex items-center gap-3">
          <button
            type="button"
            onClick={() => setShowUploadZone((prev) => !prev)}
            className="flex items-center gap-2 px-4 py-2 bg-indigo-600 hover:bg-indigo-500 text-white text-sm font-semibold rounded-xl transition-all shadow-lg shadow-indigo-600/20"
          >
            <Upload className="w-4 h-4" />
            <span>{showUploadZone ? 'Hide Import' : 'Import Trace'}</span>
          </button>
          <button
            type="button"
            onClick={fetchTraces}
            disabled={isLoading}
            className="p-2 text-muted-foreground hover:text-foreground bg-surface-raised hover:bg-surface-raised/80 rounded-xl border border-border transition-colors"
            title="Refresh traces"
          >
            <RefreshCw className={`w-4 h-4 ${isLoading ? 'animate-spin text-indigo-500 dark:text-indigo-400' : ''}`} />
          </button>
        </div>
      </div>

      {/* Alerts */}
      {error && (
        <div className="flex items-start justify-between p-4 bg-rose-500/10 border border-rose-500/30 rounded-xl text-rose-700 dark:text-rose-300 text-sm">
          <div className="flex items-center gap-2">
            <AlertTriangle className="w-4 h-4 shrink-0 text-rose-600 dark:text-rose-400" />
            <span>{error}</span>
          </div>
          <button type="button" onClick={() => setError(null)} className="text-rose-600 dark:text-rose-400 hover:text-foreground">
            <X className="w-4 h-4" />
          </button>
        </div>
      )}

      {successMessage && (
        <div className="flex items-start justify-between p-4 bg-emerald-500/10 border border-emerald-500/30 rounded-xl text-emerald-700 dark:text-emerald-300 text-sm">
          <div className="flex items-center gap-2">
            <CheckCircle2 className="w-4 h-4 shrink-0 text-emerald-600 dark:text-emerald-400" />
            <span>{successMessage}</span>
          </div>
          <button type="button" onClick={() => setSuccessMessage(null)} className="text-emerald-600 dark:text-emerald-400 hover:text-foreground">
            <X className="w-4 h-4" />
          </button>
        </div>
      )}

      {/* Upload Dropzone Area */}
      {showUploadZone && (
        <div className="bg-[var(--surface-card)] border border-border rounded-2xl p-6 shadow-xl space-y-4">
          <div className="flex items-center justify-between pb-3 border-b border-border">
            <h2 className="text-base font-semibold text-foreground flex items-center gap-2">
              <Upload className="w-4 h-4 text-indigo-600 dark:text-indigo-400" />
              <span>Import External Playwright Trace</span>
            </h2>
            <button
              type="button"
              onClick={() => {
                setShowUploadZone(false);
                setSelectedFile(null);
                setUploadError(null);
              }}
              className="text-muted-foreground hover:text-foreground"
            >
              <X className="w-4 h-4" />
            </button>
          </div>

          <div
            onDragOver={handleDragOver}
            onDragLeave={handleDragLeave}
            onDrop={handleDrop}
            className={`border-2 border-dashed rounded-xl p-8 text-center transition-all ${
              isDragging
                ? 'border-indigo-500 bg-indigo-500/10'
                : 'border-border hover:border-indigo-500/50 bg-[var(--surface-card-muted)]'
            }`}
          >
            <input
              ref={fileInputRef}
              type="file"
              accept=".zip"
              onChange={handleFileChange}
              className="hidden"
              id="trace-zip-file-input"
            />

            <div className="flex flex-col items-center justify-center max-w-md mx-auto">
              <div className="w-14 h-14 rounded-2xl bg-indigo-500/10 border border-indigo-500/20 flex items-center justify-center text-indigo-600 dark:text-indigo-400 mb-4">
                <FileArchive className="w-7 h-7" />
              </div>
              <h3 className="text-base font-semibold text-foreground mb-1">
                Drag and drop your Playwright trace ZIP here
              </h3>
              <p className="text-xs text-muted-foreground mb-5">
                Supports official Playwright test trace archives (<span className="text-foreground font-mono">.zip</span> up to 150 MB).
              </p>
              <button
                type="button"
                onClick={() => fileInputRef.current?.click()}
                disabled={isUploading}
                className="px-4 py-2 bg-surface-raised hover:bg-surface-raised/80 text-foreground text-xs font-semibold rounded-lg border border-border transition-colors"
              >
                Browse Files
              </button>
            </div>
          </div>

          {/* Selected file preview & action */}
          {selectedFile && (
            <div className="p-4 bg-[var(--surface-card-muted)] border border-border rounded-xl flex flex-col sm:flex-row sm:items-center justify-between gap-4">
              <div className="flex items-center gap-3 min-w-0">
                <div className="w-9 h-9 rounded-lg bg-emerald-500/10 border border-emerald-500/20 flex items-center justify-center text-emerald-600 dark:text-emerald-400 shrink-0">
                  <FileArchive className="w-5 h-5" />
                </div>
                <div className="min-w-0">
                  <p className="text-sm font-medium text-foreground truncate">{selectedFile.name}</p>
                  <p className="text-xs text-muted-foreground font-mono">{formatBytes(selectedFile.size)}</p>
                </div>
              </div>

              <div className="flex items-center gap-3 shrink-0">
                <button
                  type="button"
                  onClick={cancelUpload}
                  disabled={isUploading}
                  className="px-3 py-1.5 text-xs text-muted-foreground hover:text-foreground bg-surface-raised hover:bg-surface-raised/80 border border-border rounded-lg transition-colors"
                >
                  Cancel
                </button>
                <button
                  type="button"
                  onClick={handleUpload}
                  disabled={isUploading}
                  className="flex items-center gap-2 px-4 py-1.5 bg-indigo-600 hover:bg-indigo-500 disabled:opacity-50 text-white text-xs font-semibold rounded-lg transition-colors shadow-lg shadow-indigo-600/20"
                >
                  {isUploading ? (
                    <>
                      <RefreshCw className="w-3.5 h-3.5 animate-spin" />
                      <span>Validating & Uploading...</span>
                    </>
                  ) : (
                    <>
                      <Upload className="w-3.5 h-3.5" />
                      <span>Confirm & Import</span>
                    </>
                  )}
                </button>
              </div>
            </div>
          )}

          {uploadError && (
            <div className="p-3 bg-rose-500/10 border border-rose-500/30 rounded-xl text-rose-700 dark:text-rose-300 text-xs flex items-center justify-between">
              <div className="flex items-center gap-2">
                <AlertTriangle className="w-4 h-4 shrink-0 text-rose-600 dark:text-rose-400" />
                <span>{uploadError}</span>
              </div>
              <button
                type="button"
                onClick={handleUpload}
                disabled={!selectedFile || isUploading}
                className="px-2.5 py-1 text-xs font-medium text-rose-700 dark:text-rose-300 hover:text-foreground bg-rose-500/15 hover:bg-rose-500/25 rounded border border-rose-500/30 transition-colors"
              >
                Retry
              </button>
            </div>
          )}
        </div>
      )}

      {/* Library Table Section */}
      <div className="bg-[var(--surface-card)] border border-border rounded-2xl overflow-hidden shadow-sm">
        {/* Table Filters Header */}
        <div className="p-4 sm:p-5 border-b border-border bg-[var(--surface-card-muted)] flex flex-col sm:flex-row items-center justify-between gap-4">
          <div className="relative w-full sm:w-80">
            <Search className="w-4 h-4 text-muted-foreground absolute left-3 top-1/2 -translate-y-1/2" />
            <input
              type="text"
              placeholder="Search traces by name or browser..."
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              className="w-full bg-surface border border-border rounded-xl pl-9 pr-4 py-2 text-sm text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-indigo-500"
            />
          </div>

          <div className="flex items-center gap-3 w-full sm:w-auto justify-end text-xs text-muted-foreground">
            <span>Showing {sortedTraces.length} of {traces.length} traces</span>
          </div>
        </div>

        {/* Table Contents */}
        {isLoading ? (
          <div className="py-24 text-center">
            <RefreshCw className="w-8 h-8 text-indigo-500 animate-spin mx-auto mb-3" />
            <p className="text-sm font-medium text-muted-foreground">Loading trace library...</p>
          </div>
        ) : traces.length === 0 ? (
          /* Empty State */
          <div className="py-16 px-6 text-center max-w-lg mx-auto">
            <div className="w-16 h-16 rounded-2xl bg-indigo-500/10 border border-indigo-500/20 flex items-center justify-center text-indigo-600 dark:text-indigo-400 mx-auto mb-4">
              <Activity className="w-8 h-8" />
            </div>
            <h3 className="text-lg font-bold text-foreground mb-2">No Imported Traces Yet</h3>
            <p className="text-sm text-muted-foreground mb-6 leading-relaxed">
              Import Playwright traces generated by your CI/CD pipelines, local test runs, or external test suites. Inspect actions, DOM snapshots, network traffic, and console output directly inside OpenAutomate.
            </p>

            <button
              type="button"
              onClick={() => {
                setShowUploadZone(true);
                setTimeout(() => fileInputRef.current?.click(), 100);
              }}
              className="inline-flex items-center gap-2 px-5 py-2.5 bg-indigo-600 hover:bg-indigo-500 text-white text-sm font-semibold rounded-xl shadow-lg shadow-indigo-600/20 transition-all"
            >
              <Upload className="w-4 h-4" />
              <span>Import Your First Trace</span>
            </button>
          </div>
        ) : sortedTraces.length === 0 ? (
          <div className="py-16 text-center text-muted-foreground text-sm">
            No imported traces match "{searchQuery}"
          </div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-left border-collapse">
              <thead>
                <tr className="border-b border-border bg-[var(--surface-card-muted)] text-[11px] font-semibold text-muted-foreground uppercase tracking-wider">
                  <th
                    onClick={() => toggleSort('name')}
                    className="py-3.5 px-4 cursor-pointer hover:text-foreground transition-colors"
                  >
                    <div className="flex items-center gap-1.5">
                      <span>Trace</span>
                      <ArrowUpDown className="w-3 h-3" />
                    </div>
                  </th>
                  <th className="py-3.5 px-4">Source</th>
                  <th className="py-3.5 px-4">Browser</th>
                  <th
                    onClick={() => toggleSort('duration')}
                    className="py-3.5 px-4 cursor-pointer hover:text-foreground transition-colors"
                  >
                    <div className="flex items-center gap-1.5">
                      <span>Duration</span>
                      <ArrowUpDown className="w-3 h-3" />
                    </div>
                  </th>
                  <th
                    onClick={() => toggleSort('size')}
                    className="py-3.5 px-4 cursor-pointer hover:text-foreground transition-colors"
                  >
                    <div className="flex items-center gap-1.5">
                      <span>Size</span>
                      <ArrowUpDown className="w-3 h-3" />
                    </div>
                  </th>
                  <th
                    onClick={() => toggleSort('date')}
                    className="py-3.5 px-4 cursor-pointer hover:text-foreground transition-colors"
                  >
                    <div className="flex items-center gap-1.5">
                      <span>Imported</span>
                      <ArrowUpDown className="w-3 h-3" />
                    </div>
                  </th>
                  <th className="py-3.5 px-4">Status</th>
                  <th className="py-3.5 px-4 text-right">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-border text-sm">
                {sortedTraces.map((trace) => (
                  <tr key={trace.id} className="hover:bg-surface-raised/50 transition-colors group">
                    {/* Trace Name & original filename */}
                    <td className="py-3 px-4 min-w-[200px]">
                      <div className="font-semibold text-foreground group-hover:text-indigo-600 dark:group-hover:text-indigo-300 transition-colors">
                        {trace.name}
                      </div>
                      <div className="text-xs text-muted-foreground font-mono truncate max-w-xs" title={trace.originalFilename}>
                        {trace.originalFilename}
                      </div>
                    </td>

                    {/* Source */}
                    <td className="py-3 px-4 whitespace-nowrap">
                      <span className="px-2 py-0.5 text-[10px] font-semibold bg-cyan-500/10 text-cyan-700 dark:text-cyan-300 border border-cyan-500/30 rounded-full">
                        External Import
                      </span>
                    </td>

                    {/* Browser */}
                    <td className="py-3 px-4 whitespace-nowrap text-xs text-foreground">
                      <div className="flex items-center gap-1.5">
                        <Globe className="w-3.5 h-3.5 text-muted-foreground" />
                        <span>
                          {trace.browserName
                            ? `${trace.browserName} ${trace.browserVersion && trace.browserVersion !== 'Unknown' ? trace.browserVersion : ''}`
                            : 'Unknown'}
                        </span>
                      </div>
                    </td>

                    {/* Duration */}
                    <td className="py-3 px-4 whitespace-nowrap text-xs text-foreground font-mono">
                      <div className="flex items-center gap-1.5">
                        <Clock className="w-3.5 h-3.5 text-muted-foreground" />
                        <span>{formatDuration(trace.traceDurationMs)}</span>
                      </div>
                    </td>

                    {/* Size */}
                    <td className="py-3 px-4 whitespace-nowrap text-xs text-foreground font-mono">
                      <div className="flex items-center gap-1.5">
                        <HardDrive className="w-3.5 h-3.5 text-muted-foreground" />
                        <span>{formatBytes(trace.sizeBytes)}</span>
                      </div>
                    </td>

                    {/* Date */}
                    <td className="py-3 px-4 whitespace-nowrap text-xs text-muted-foreground">
                      {new Date(trace.createdAt).toLocaleString()}
                    </td>

                    {/* Status */}
                    <td className="py-3 px-4 whitespace-nowrap">
                      {trace.validationStatus === 'READY' ? (
                        <span className="inline-flex items-center gap-1.5 px-2 py-0.5 text-[10px] font-semibold bg-emerald-500/10 text-emerald-700 dark:text-emerald-400 border border-emerald-500/30 rounded-full">
                          <span className="w-1.5 h-1.5 rounded-full bg-emerald-500 dark:bg-emerald-400 animate-pulse" />
                          <span>Ready</span>
                        </span>
                      ) : (
                        <span className="inline-flex items-center gap-1.5 px-2 py-0.5 text-[10px] font-semibold bg-rose-500/10 text-rose-700 dark:text-rose-400 border border-rose-500/30 rounded-full">
                          <span>{trace.validationStatus}</span>
                        </span>
                      )}
                    </td>

                    {/* Actions */}
                    <td className="py-3 px-4 whitespace-nowrap text-right">
                      <div className="flex items-center justify-end gap-1.5">
                        <button
                          type="button"
                          onClick={() => setSelectedTraceForViewing(trace)}
                          className="flex items-center gap-1 px-2.5 py-1 text-xs font-semibold bg-indigo-600 hover:bg-indigo-500 text-white rounded-lg transition-colors shadow-sm shadow-indigo-600/30"
                          title="Open in Playwright Trace Viewer"
                        >
                          <Activity className="w-3.5 h-3.5" />
                          <span>Open Trace</span>
                        </button>

                        <a
                          href={api.getImportedTraceContentUrl(projectId, trace.id, true)}
                          download={trace.originalFilename}
                          className="p-1.5 text-muted-foreground hover:text-foreground bg-surface-raised hover:bg-surface-raised/80 border border-border rounded-lg transition-colors"
                          title="Download ZIP archive"
                        >
                          <Download className="w-3.5 h-3.5" />
                        </a>

                        <button
                          type="button"
                          onClick={() => {
                            setRenamingTrace(trace);
                            setNewName(trace.name);
                          }}
                          className="p-1.5 text-muted-foreground hover:text-foreground bg-surface-raised hover:bg-surface-raised/80 border border-border rounded-lg transition-colors"
                          title="Rename trace"
                        >
                          <Edit2 className="w-3.5 h-3.5" />
                        </button>

                        <button
                          type="button"
                          onClick={() => setDeletingTrace(trace)}
                          className="p-1.5 text-muted-foreground hover:text-rose-600 dark:hover:text-rose-400 bg-surface-raised hover:bg-surface-raised/80 border border-border rounded-lg transition-colors"
                          title="Delete trace"
                        >
                          <Trash2 className="w-3.5 h-3.5" />
                        </button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {/* Reused Playwright Trace Viewer Modal */}
      {selectedTraceForViewing && (
        <TraceViewerModal
          isOpen={Boolean(selectedTraceForViewing)}
          projectId={projectId}
          customViewerUrl={api.getEmbeddedImportedTraceViewerUrl(projectId, selectedTraceForViewing.id)}
          customDownloadUrl={api.getImportedTraceContentUrl(projectId, selectedTraceForViewing.id, true)}
          customDownloadFilename={selectedTraceForViewing.originalFilename}
          testCaseName={selectedTraceForViewing.name}
          sourceType="EXTERNAL_IMPORT"
          traceSizeFormatted={formatBytes(selectedTraceForViewing.sizeBytes)}
          onClose={() => setSelectedTraceForViewing(null)}
        />
      )}

      {/* Rename Dialog Modal */}
      {renamingTrace && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/60 backdrop-blur-sm animate-in fade-in duration-150">
          <form
            onSubmit={handleRename}
            className="bg-[var(--surface-card)] border border-border rounded-2xl p-6 max-w-md w-full shadow-2xl space-y-4"
          >
            <div className="flex items-center justify-between pb-3 border-b border-border">
              <h3 className="text-base font-semibold text-foreground">Rename Imported Trace</h3>
              <button
                type="button"
                onClick={() => setRenamingTrace(null)}
                className="text-muted-foreground hover:text-foreground"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            <div>
              <label className="block text-xs font-medium text-muted-foreground mb-1">Display Name</label>
              <input
                type="text"
                value={newName}
                onChange={(e) => setNewName(e.target.value)}
                required
                className="w-full bg-surface border border-border rounded-xl px-3 py-2 text-sm text-foreground focus:outline-none focus:border-indigo-500"
                placeholder="Enter trace name"
                autoFocus
              />
              <p className="mt-1.5 text-[11px] text-muted-foreground">
                Original filename ({renamingTrace.originalFilename}) remains unchanged for downloads.
              </p>
            </div>

            <div className="flex items-center justify-end gap-3 pt-3 border-t border-border">
              <button
                type="button"
                onClick={() => setRenamingTrace(null)}
                disabled={isRenaming}
                className="px-4 py-2 text-xs font-semibold text-muted-foreground hover:text-foreground bg-surface-raised hover:bg-surface-raised/80 border border-border rounded-xl transition-colors"
              >
                Cancel
              </button>
              <button
                type="submit"
                disabled={isRenaming || !newName.trim()}
                className="px-4 py-2 text-xs font-semibold text-white bg-indigo-600 hover:bg-indigo-500 disabled:opacity-50 rounded-xl transition-colors shadow-lg shadow-indigo-600/20"
              >
                {isRenaming ? 'Saving...' : 'Save Name'}
              </button>
            </div>
          </form>
        </div>
      )}

      {/* Delete Confirmation Modal */}
      {deletingTrace && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/60 backdrop-blur-sm animate-in fade-in duration-150">
          <div className="bg-[var(--surface-card)] border border-border rounded-2xl p-6 max-w-md w-full shadow-2xl space-y-4">
            <div className="flex items-center gap-3 text-rose-600 dark:text-rose-400">
              <div className="w-10 h-10 rounded-xl bg-rose-500/10 border border-rose-500/20 flex items-center justify-center">
                <AlertTriangle className="w-5 h-5" />
              </div>
              <div>
                <h3 className="text-base font-semibold text-foreground">Delete Imported Trace</h3>
                <p className="text-xs text-muted-foreground">This action cannot be undone.</p>
              </div>
            </div>

            <p className="text-sm text-muted-foreground leading-relaxed">
              Are you sure you want to delete <span className="font-semibold text-foreground font-mono">'{deletingTrace.name}'</span>? Its archive file and all associated metadata will be permanently removed.
            </p>

            <div className="flex items-center justify-end gap-3 pt-3 border-t border-border">
              <button
                type="button"
                onClick={() => setDeletingTrace(null)}
                disabled={isDeleting}
                className="px-4 py-2 text-xs font-semibold text-muted-foreground hover:text-foreground bg-surface-raised hover:bg-surface-raised/80 border border-border rounded-xl transition-colors"
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={handleDelete}
                disabled={isDeleting}
                className="px-4 py-2 text-xs font-semibold text-white bg-rose-600 hover:bg-rose-500 disabled:opacity-50 rounded-xl transition-colors shadow-lg shadow-rose-600/20"
              >
                {isDeleting ? 'Deleting...' : 'Delete Trace'}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
