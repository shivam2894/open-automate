import React, { useState, useEffect } from 'react';
import {
  X,
  Save,
  Plus,
  Trash2,
  RefreshCw,
  AlertCircle,
  AlertTriangle,
  Table,
  CheckCircle2,
  ArrowLeft,
} from 'lucide-react';
import { api } from '../../api/client';
import { DatasetGridResponse, DatasetMetadata, SaveDatasetEditsRequest } from '../../types';

interface DatasetGridEditorProps {
  projectId: string;
  datasetId: string;
  onClose: () => void;
  onSaved?: (updated: DatasetMetadata) => void;
}

export const DatasetGridEditor: React.FC<DatasetGridEditorProps> = ({
  projectId,
  datasetId,
  onClose,
  onSaved,
}) => {
  const [gridData, setGridData] = useState<DatasetGridResponse | null>(null);
  const [rows, setRows] = useState<Record<string, string>[]>([]);
  const [dirtyRows, setDirtyRows] = useState<Set<number>>(new Set());
  const [isLoading, setIsLoading] = useState<boolean>(true);
  const [isSaving, setIsSaving] = useState<boolean>(false);
  const [error, setError] = useState<string | null>(null);
  const [successMessage, setSuccessMessage] = useState<string | null>(null);
  const [conflictPrompt, setConflictPrompt] = useState<string | null>(null);

  const fetchGrid = async () => {
    setIsLoading(true);
    setError(null);
    setConflictPrompt(null);
    try {
      const res = await api.getDatasetGrid(projectId, datasetId, 1, 200);
      setGridData(res);
      setRows(res.rows.map((r) => ({ ...r })));
      setDirtyRows(new Set());
    } catch (err: any) {
      setError(err.apiError?.message || err.message || 'Failed to load dataset rows');
    } finally {
      setIsLoading(false);
    }
  };

  useEffect(() => {
    fetchGrid();
  }, [projectId, datasetId]);

  const handleCellChange = (rowIndex: number, column: string, value: string) => {
    const updated = [...rows];
    updated[rowIndex] = { ...updated[rowIndex], [column]: value };
    setRows(updated);
    setDirtyRows((prev) => new Set(prev).add(rowIndex));
    setSuccessMessage(null);
  };

  const handleAddRow = () => {
    if (!gridData) return;
    const newRow: Record<string, string> = {};
    for (const col of gridData.columns) {
      newRow[col] = '';
    }
    const newIdx = rows.length;
    setRows([...rows, newRow]);
    setDirtyRows((prev) => new Set(prev).add(newIdx));
    setSuccessMessage(null);
  };

  const handleDeleteRow = (rowIndex: number) => {
    const updated = rows.filter((_, idx) => idx !== rowIndex);
    setRows(updated);
    setDirtyRows(new Set(Array.from({ length: updated.length }, (_, i) => i)));
    setSuccessMessage(null);
  };

  const handleSave = async () => {
    if (!gridData) return;
    setIsSaving(true);
    setError(null);
    setSuccessMessage(null);
    setConflictPrompt(null);

    const payload: SaveDatasetEditsRequest = {
      expectedVersion: gridData.version,
      columns: gridData.columns,
      rows,
    };

    try {
      const updated = await api.saveDatasetEdits(projectId, datasetId, payload);
      setGridData((prev) =>
        prev
          ? {
              ...prev,
              version: updated.version,
              totalRows: updated.rowCount,
            }
          : null
      );
      setDirtyRows(new Set());
      setSuccessMessage(`Saved successfully (Version ${updated.version})`);
      if (onSaved) {
        onSaved(updated);
      }
    } catch (err: any) {
      if (err.status === 409 || err.apiError?.status === 409) {
        setConflictPrompt(
          err.apiError?.message ||
            'Concurrent modification detected: another user or process updated this dataset. Reload latest version?'
        );
      } else {
        setError(err.apiError?.message || err.message || 'Failed to save dataset edits');
      }
    } finally {
      setIsSaving(false);
    }
  };

  return (
    <div className="fixed inset-0 z-50 flex flex-col bg-slate-950 text-slate-100 animate-in fade-in duration-150">
      {/* Top Header Toolbar */}
      <div className="flex items-center justify-between px-6 py-4 border-b border-slate-800 bg-slate-900/80 backdrop-blur-sm shrink-0">
        <div className="flex items-center gap-3">
          <button
            onClick={onClose}
            className="p-1.5 rounded-lg text-slate-400 hover:text-white hover:bg-slate-800 transition-colors"
            title="Back to Datasets"
          >
            <ArrowLeft className="w-5 h-5" />
          </button>
          <div className="flex items-center gap-2">
            <Table className="w-5 h-5 text-indigo-400" />
            <h1 className="text-lg font-semibold text-white">
              {gridData ? gridData.name : 'Dataset Grid Editor'}
            </h1>
          </div>
          {gridData && (
            <div className="flex items-center gap-2 text-xs">
              <span className="px-2 py-0.5 rounded-full font-medium bg-indigo-500/10 text-indigo-400 border border-indigo-500/30">
                {gridData.format}
              </span>
              <span className="px-2 py-0.5 rounded-full font-medium bg-slate-800 text-slate-300 border border-slate-700">
                v{gridData.version}
              </span>
              <span className="text-slate-400">
                {rows.length} {rows.length === 1 ? 'row' : 'rows'} • {gridData.columns.length} columns
              </span>
              {dirtyRows.size > 0 && (
                <span className="px-2 py-0.5 rounded-full text-amber-400 bg-amber-500/10 border border-amber-500/30 font-medium">
                  {dirtyRows.size} unsaved {dirtyRows.size === 1 ? 'row' : 'rows'}
                </span>
              )}
            </div>
          )}
        </div>

        <div className="flex items-center gap-3">
          <button
            onClick={handleAddRow}
            disabled={isLoading || isSaving}
            className="flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium text-slate-200 bg-slate-800 hover:bg-slate-700 rounded-lg transition-colors border border-slate-700"
          >
            <Plus className="w-4 h-4 text-emerald-400" />
            <span>Add Row</span>
          </button>
          <button
            onClick={fetchGrid}
            disabled={isLoading || isSaving}
            className="p-1.5 rounded-lg text-slate-400 hover:text-white hover:bg-slate-800 transition-colors"
            title="Reload Grid"
          >
            <RefreshCw className={`w-4 h-4 ${isLoading ? 'animate-spin' : ''}`} />
          </button>
          <button
            onClick={handleSave}
            disabled={isLoading || isSaving || dirtyRows.size === 0}
            className="flex items-center gap-2 px-4 py-1.5 text-xs font-semibold text-white bg-indigo-600 hover:bg-indigo-500 rounded-lg shadow-lg shadow-indigo-600/30 transition-all disabled:opacity-50 disabled:cursor-not-allowed"
          >
            {isSaving ? (
              <RefreshCw className="w-4 h-4 animate-spin" />
            ) : (
              <Save className="w-4 h-4" />
            )}
            <span>Save Changes</span>
          </button>
          <button
            onClick={onClose}
            className="text-slate-400 hover:text-white p-1 rounded-lg hover:bg-slate-800 transition-colors ml-2"
          >
            <X className="w-5 h-5" />
          </button>
        </div>
      </div>

      {/* Alert Notices */}
      {error && (
        <div className="flex items-center gap-2 px-6 py-2 bg-rose-500/10 border-b border-rose-500/30 text-rose-300 text-xs">
          <AlertCircle className="w-4 h-4 shrink-0 text-rose-400" />
          <span>{error}</span>
        </div>
      )}
      {successMessage && (
        <div className="flex items-center gap-2 px-6 py-2 bg-emerald-500/10 border-b border-emerald-500/30 text-emerald-300 text-xs">
          <CheckCircle2 className="w-4 h-4 shrink-0 text-emerald-400" />
          <span>{successMessage}</span>
        </div>
      )}
      {conflictPrompt && (
        <div className="flex items-center justify-between px-6 py-3 bg-amber-500/10 border-b border-amber-500/30 text-amber-200 text-sm">
          <div className="flex items-center gap-2">
            <AlertTriangle className="w-5 h-5 shrink-0 text-amber-400" />
            <span>{conflictPrompt}</span>
          </div>
          <div className="flex items-center gap-2">
            <button
              onClick={fetchGrid}
              className="px-3 py-1 bg-amber-600 hover:bg-amber-500 text-white rounded text-xs font-medium"
            >
              Reload Latest
            </button>
            <button
              onClick={() => setConflictPrompt(null)}
              className="px-3 py-1 bg-slate-800 hover:bg-slate-700 text-slate-300 rounded text-xs font-medium"
            >
              Dismiss
            </button>
          </div>
        </div>
      )}

      {/* Data Grid Area */}
      <div className="flex-1 overflow-auto bg-slate-950 p-4">
        {isLoading ? (
          <div className="flex flex-col items-center justify-center h-64 text-slate-400 gap-3">
            <RefreshCw className="w-8 h-8 animate-spin text-indigo-400" />
            <p className="text-sm">Loading dataset cells...</p>
          </div>
        ) : !gridData || gridData.columns.length === 0 ? (
          <div className="flex flex-col items-center justify-center h-64 text-slate-400 gap-2">
            <Table className="w-12 h-12 text-slate-600" />
            <p className="text-sm">Dataset has no columns or data</p>
          </div>
        ) : (
          <div className="border border-slate-800 rounded-lg overflow-hidden shadow-xl bg-slate-900/60 inline-block min-w-full">
            <table className="w-full border-collapse text-left text-xs font-mono">
              <thead>
                <tr className="bg-slate-900 border-b border-slate-700 text-slate-300 uppercase tracking-wider sticky top-0 z-10">
                  <th className="px-3 py-2.5 w-12 text-center text-slate-500 border-r border-slate-800 font-sans">
                    #
                  </th>
                  {gridData.columns.map((col) => (
                    <th
                      key={col}
                      className="px-4 py-2.5 font-semibold border-r border-slate-800 last:border-r-0 min-w-[140px]"
                    >
                      {col}
                    </th>
                  ))}
                  <th className="px-3 py-2.5 w-10 text-center font-sans"></th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-800/80">
                {rows.map((row, rIdx) => {
                  const isDirty = dirtyRows.has(rIdx);
                  return (
                    <tr
                      key={rIdx}
                      className={`hover:bg-slate-800/40 transition-colors ${
                        isDirty ? 'bg-amber-500/5' : ''
                      }`}
                    >
                      <td className="px-3 py-2 text-center text-slate-500 border-r border-slate-800 font-sans select-none">
                        {rIdx + 1}
                      </td>
                      {gridData.columns.map((col) => (
                        <td
                          key={col}
                          className="p-1 border-r border-slate-800 last:border-r-0"
                        >
                          <input
                            type="text"
                            value={row[col] ?? ''}
                            onChange={(e) => handleCellChange(rIdx, col, e.target.value)}
                            className={`w-full px-2 py-1.5 bg-transparent border-0 rounded focus:ring-1 focus:ring-indigo-500 focus:bg-slate-800/90 text-slate-100 placeholder-slate-600 text-xs font-mono transition-all ${
                              isDirty ? 'text-amber-200' : ''
                            }`}
                          />
                        </td>
                      ))}
                      <td className="px-2 py-1 text-center">
                        <button
                          onClick={() => handleDeleteRow(rIdx)}
                          className="p-1 text-slate-500 hover:text-rose-400 rounded transition-colors"
                          title="Delete row"
                        >
                          <Trash2 className="w-3.5 h-3.5" />
                        </button>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </div>
  );
};
