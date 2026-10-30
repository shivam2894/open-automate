import React, { useState, useEffect, useRef, useCallback } from 'react';
import { X, Upload, AlertCircle, FileSpreadsheet, CheckCircle2 } from 'lucide-react';
import { api } from '../../api/client';
import { DatasetUploadResponse } from '../../types';
import { ds, TopCardHighlight } from '../../styles/design-system';

interface DatasetImportModalProps {
  projectId: string;
  isOpen: boolean;
  onClose: () => void;
  onSuccess: (uploaded: DatasetUploadResponse) => void;
}

const SUPPORTED_EXTENSIONS = ['.csv', '.tsv', '.json', '.xls', '.xlsx', '.xml', '.yaml', '.yml'];

export const DatasetImportModal: React.FC<DatasetImportModalProps> = ({
  projectId,
  isOpen,
  onClose,
  onSuccess,
}) => {
  const fileInputRef = useRef<HTMLInputElement>(null);
  const [selectedFile, setSelectedFile] = useState<File | null>(null);
  const [formatHint, setFormatHint] = useState<string>('');
  const [overwrite, setOverwrite] = useState<boolean>(false);
  const [isUploading, setIsUploading] = useState<boolean>(false);
  const [error, setError] = useState<string | null>(null);
  const [isDragging, setIsDragging] = useState<boolean>(false);

  const resetForm = useCallback(() => {
    setSelectedFile(null);
    setFormatHint('');
    setOverwrite(false);
    setIsUploading(false);
    setError(null);
    setIsDragging(false);
    if (fileInputRef.current) {
      fileInputRef.current.value = '';
    }
  }, []);

  const handleClose = useCallback(() => {
    resetForm();
    onClose();
  }, [resetForm, onClose]);

  useEffect(() => {
    if (isOpen) {
      resetForm();
    }
  }, [isOpen, resetForm]);

  useEffect(() => {
    if (!isOpen) return;
    const handleKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape' && !isUploading) {
        handleClose();
      }
    };
    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, [isOpen, isUploading, handleClose]);

  if (!isOpen) return null;

  const validateFile = (file: File): boolean => {
    setError(null);
    if (file.size > 5 * 1024 * 1024) {
      setError(`File size (${(file.size / (1024 * 1024)).toFixed(2)} MB) exceeds 5 MB limit.`);
      setSelectedFile(null);
      if (fileInputRef.current) {
        fileInputRef.current.value = '';
      }
      return false;
    }
    const lower = file.name.toLowerCase();
    const hasValidExt = SUPPORTED_EXTENSIONS.some((ext) => lower.endsWith(ext));
    if (!hasValidExt) {
      setError(`Unsupported file extension. Supported formats: ${SUPPORTED_EXTENSIONS.join(', ')}`);
      setSelectedFile(null);
      if (fileInputRef.current) {
        fileInputRef.current.value = '';
      }
      return false;
    }
    return true;
  };

  const handleFileChange = (e: React.ChangeEvent<HTMLInputElement>) => {
    if (e.target.files && e.target.files[0]) {
      const file = e.target.files[0];
      if (validateFile(file)) {
        setSelectedFile(file);
      }
    }
  };

  const handleDrop = (e: React.DragEvent<HTMLDivElement>) => {
    e.preventDefault();
    setIsDragging(false);
    if (e.dataTransfer.files && e.dataTransfer.files[0]) {
      const file = e.dataTransfer.files[0];
      if (validateFile(file)) {
        setSelectedFile(file);
      }
    }
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!selectedFile) {
      setError('Please select a dataset file to import.');
      return;
    }

    setIsUploading(true);
    setError(null);

    try {
      const res = await api.uploadDataset(
        projectId,
        selectedFile,
        formatHint || undefined,
        overwrite
      );
      onSuccess(res);
      handleClose();
    } catch (err: any) {
      setError(err.apiError?.message || err.message || 'Failed to import dataset');
    } finally {
      setIsUploading(false);
    }
  };

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/60 backdrop-blur-sm p-4 animate-in fade-in duration-150"
      onClick={(e) => {
        if (e.target === e.currentTarget && !isUploading) {
          handleClose();
        }
      }}
    >
      <div className="relative bg-card/95 backdrop-blur-xl border border-border rounded-2xl shadow-2xl w-full max-w-lg overflow-hidden text-foreground">
        <TopCardHighlight />
        <div className="flex items-center justify-between px-6 py-4 border-b border-border bg-card/60">
          <div className="flex items-center gap-2.5">
            <div className="p-1.5 rounded-lg bg-primary/10 text-primary border border-primary/20">
              <FileSpreadsheet className="w-5 h-5" />
            </div>
            <h2 className="text-base font-bold text-foreground">Import Dataset</h2>
          </div>
          <button
            onClick={handleClose}
            className="text-muted-foreground hover:text-foreground transition-colors p-1.5 rounded-lg hover:bg-card"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        <form onSubmit={handleSubmit} className="p-6 space-y-5">
          {error && (
            <div className="flex items-start gap-3 p-3.5 bg-destructive/10 border border-destructive/30 rounded-xl text-destructive text-sm">
              <AlertCircle className="w-5 h-5 text-destructive shrink-0 mt-0.5" />
              <div className="flex-1">{error}</div>
            </div>
          )}

          {/* Drag and Drop Area */}
          <div
            onDragOver={(e) => {
              e.preventDefault();
              setIsDragging(true);
            }}
            onDragLeave={() => setIsDragging(false)}
            onDrop={handleDrop}
            className={`border-2 border-dashed rounded-xl p-6 text-center cursor-pointer transition-all ${
              isDragging
                ? 'border-primary bg-primary/10'
                : selectedFile
                ? 'border-emerald-500/50 bg-emerald-500/5'
                : 'border-border/80 hover:border-input-strong bg-background/50'
            }`}
            onClick={() => fileInputRef.current?.click()}
          >
            <input
              ref={fileInputRef}
              id="dataset-file-input"
              type="file"
              accept=".csv,.tsv,.json,.xls,.xlsx,.xml,.yaml,.yml"
              className="hidden"
              onChange={handleFileChange}
            />
            {selectedFile ? (
              <div className="flex flex-col items-center gap-2">
                <CheckCircle2 className="w-10 h-10 text-emerald-400" />
                <p className="font-semibold text-foreground font-mono">{selectedFile.name}</p>
                <p className="text-xs text-muted-foreground font-mono">
                  {(selectedFile.size / 1024).toFixed(1)} KB • Click or drop another file to replace
                </p>
              </div>
            ) : (
              <div className="flex flex-col items-center gap-2">
                <Upload className="w-10 h-10 text-muted-foreground/60" />
                <p className="text-sm font-medium text-foreground">
                  Click to select or drag and drop a dataset file
                </p>
                <p className="text-xs text-muted-foreground font-mono">
                  Supports CSV, TSV, JSON, XLS, XLSX, XML, YAML, YML (Max 5 MB)
                </p>
              </div>
            )}
          </div>

          {/* Format Hint Option */}
          <div>
            <label className="block text-xs font-mono font-semibold text-muted-foreground uppercase tracking-wider mb-1.5">
              Format Specification (Optional)
            </label>
            <select
              value={formatHint}
              onChange={(e) => setFormatHint(e.target.value)}
              className={ds.input.select}
            >
              <option value="">Auto-detect from extension</option>
              <option value="CSV">CSV (Comma-Separated)</option>
              <option value="TSV">TSV (Tab-Separated)</option>
              <option value="JSON">JSON (Array of Objects)</option>
              <option value="XLSX">XLSX (Excel Spreadsheet)</option>
              <option value="XLS">XLS (Excel Legacy)</option>
              <option value="XML">XML</option>
              <option value="YAML">YAML / YML</option>
            </select>
          </div>

          {/* Overwrite Checkbox */}
          <div className="flex items-center gap-2.5 pt-1">
            <input
              id="overwrite-checkbox"
              type="checkbox"
              checked={overwrite}
              onChange={(e) => setOverwrite(e.target.checked)}
              className="rounded bg-background border-border text-primary focus:ring-primary w-4 h-4 cursor-pointer"
            />
            <label htmlFor="overwrite-checkbox" className="text-sm text-foreground select-none cursor-pointer">
              Overwrite existing dataset if name matches
            </label>
          </div>

          {/* Action Buttons */}
          <div className="flex items-center justify-end gap-3 pt-3 border-t border-border">
            <button
              type="button"
              onClick={handleClose}
              disabled={isUploading}
              className={ds.button.secondary}
            >
              Cancel
            </button>
            <button
              type="submit"
              disabled={isUploading || !selectedFile}
              className={ds.button.primary}
            >
              {isUploading ? (
                <>
                  <div className="w-4 h-4 border-2 border-primary-foreground/30 border-t-primary-foreground rounded-full animate-spin" />
                  <span>Importing...</span>
                </>
              ) : (
                <>
                  <Upload className="w-4 h-4" />
                  <span>Import Dataset</span>
                </>
              )}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
};
