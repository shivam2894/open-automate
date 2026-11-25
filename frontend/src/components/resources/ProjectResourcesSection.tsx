import React, { useState, useEffect, useRef } from 'react';
import {
  UploadCloud,
  FileText,
  FileImage,
  FileCode,
  File,
  Download,
  Trash2,
  Copy,
  Check,
  Search,
  RefreshCw,
  FolderOpen,
  AlertCircle,
  HardDrive,
  Info
} from 'lucide-react';
import { api, ApiClientError } from '../../api/client';
import { ProjectResource } from '../../types';
import { ds, TopCardHighlight } from '../../styles/design-system';

interface ProjectResourcesSectionProps {
  projectId: string;
}

export const ProjectResourcesSection: React.FC<ProjectResourcesSectionProps> = ({ projectId }) => {
  const [resources, setResources] = useState<ProjectResource[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [isUploading, setIsUploading] = useState(false);
  const [searchQuery, setSearchQuery] = useState('');
  const [subpath, setSubpath] = useState('');
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [copiedPath, setCopiedPath] = useState<string | null>(null);
  const [isDragOver, setIsDragOver] = useState(false);
  const fileInputRef = useRef<HTMLInputElement>(null);

  const fetchResources = async () => {
    setIsLoading(true);
    setErrorMessage(null);
    try {
      const data = await api.listProjectResources(projectId);
      setResources(data);
    } catch (err: unknown) {
      if (err instanceof ApiClientError) {
        setErrorMessage(err.message);
      } else if (err instanceof Error) {
        setErrorMessage(err.message);
      } else {
        setErrorMessage('Failed to load project resources');
      }
    } finally {
      setIsLoading(false);
    }
  };

  useEffect(() => {
    fetchResources();
  }, [projectId]);

  const handleFileUpload = async (files: FileList | null) => {
    if (!files || files.length === 0) return;
    setIsUploading(true);
    setErrorMessage(null);

    try {
      for (let i = 0; i < files.length; i++) {
        await api.uploadProjectResource(projectId, files[i], subpath);
      }
      setSubpath('');
      if (fileInputRef.current) {
        fileInputRef.current.value = '';
      }
      await fetchResources();
    } catch (err: unknown) {
      if (err instanceof ApiClientError) {
        setErrorMessage(err.message);
      } else if (err instanceof Error) {
        setErrorMessage(err.message);
      } else {
        setErrorMessage('Failed to upload resource file');
      }
    } finally {
      setIsUploading(false);
    }
  };

  const handleDelete = async (relativePath: string) => {
    if (!window.confirm(`Are you sure you want to delete "${relativePath}"?`)) {
      return;
    }
    setErrorMessage(null);
    try {
      await api.deleteProjectResource(projectId, relativePath);
      await fetchResources();
    } catch (err: unknown) {
      if (err instanceof ApiClientError) {
        setErrorMessage(err.message);
      } else if (err instanceof Error) {
        setErrorMessage(err.message);
      } else {
        setErrorMessage('Failed to delete resource file');
      }
    }
  };

  const handleCopyPath = (path: string) => {
    navigator.clipboard.writeText(path);
    setCopiedPath(path);
    setTimeout(() => {
      setCopiedPath(null);
    }, 2000);
  };

  const formatFileSize = (bytes: number): string => {
    if (bytes < 1024) return `${bytes} B`;
    if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
    return `${(bytes / (1024 * 1024)).toFixed(2)} MB`;
  };

  const getFileIcon = (ext: string) => {
    const e = ext.toLowerCase();
    if (['png', 'jpg', 'jpeg', 'gif', 'svg', 'webp'].includes(e)) {
      return <FileImage className="w-4 h-4 text-emerald-400" />;
    }
    if (['json', 'yaml', 'yml', 'xml', 'csv', 'tsv'].includes(e)) {
      return <FileCode className="w-4 h-4 text-cyan" />;
    }
    if (['pdf', 'doc', 'docx', 'txt', 'rtf'].includes(e)) {
      return <FileText className="w-4 h-4 text-primary" />;
    }
    return <File className="w-4 h-4 text-muted-foreground" />;
  };

  const filteredResources = resources.filter((r) =>
    r.name.toLowerCase().includes(searchQuery.toLowerCase()) ||
    r.relativePath.toLowerCase().includes(searchQuery.toLowerCase())
  );

  return (
    <div className="space-y-6">
      {/* Header & Upload Card */}
      <div className={`p-6 ${ds.card.base}`}>
        <TopCardHighlight />
        <div className="flex flex-col md:flex-row items-start md:items-center justify-between gap-4 pb-4 border-b border-border/70">
          <div>
            <div className="flex items-center gap-2.5">
              <div className="p-2.5 rounded-xl bg-primary/10 text-primary border border-primary/20 shadow-[0_0_15px_-3px_var(--glow-primary)]">
                <HardDrive className="w-5 h-5" />
              </div>
              <div>
                <h2 className="text-lg font-bold text-foreground">Project Test Resources & Dummy Files</h2>
                <p className="text-xs text-muted-foreground">
                  Dummy files uploaded here are saved into <code className="font-mono text-primary bg-primary/10 px-1 py-0.5 rounded">resources/</code> and automatically dispatched to browser workers for file upload test steps.
                </p>
              </div>
            </div>
          </div>
          <button
            onClick={fetchResources}
            disabled={isLoading}
            className={ds.button.secondary}
            title="Refresh resource list"
          >
            <RefreshCw className={`w-3.5 h-3.5 ${isLoading ? 'animate-spin' : ''}`} />
            <span>Refresh</span>
          </button>
        </div>

        {errorMessage && (
          <div className="mt-4 p-3 rounded-xl bg-destructive/10 border border-destructive/30 flex items-center gap-3 text-xs text-destructive">
            <AlertCircle className="w-4 h-4 flex-shrink-0" />
            <span>{errorMessage}</span>
          </div>
        )}

        {/* Drag and Drop Zone */}
        <div
          onDragOver={(e) => {
            e.preventDefault();
            setIsDragOver(true);
          }}
          onDragLeave={() => setIsDragOver(false)}
          onDrop={(e) => {
            e.preventDefault();
            setIsDragOver(false);
            handleFileUpload(e.dataTransfer.files);
          }}
          className={`mt-4 border-2 border-dashed rounded-xl p-6 text-center transition-all cursor-pointer ${
            isDragOver
              ? 'border-primary bg-primary/10'
              : 'border-border/80 hover:border-primary/50 bg-background/40 hover:bg-background/60'
          }`}
          onClick={() => fileInputRef.current?.click()}
        >
          <input
            ref={fileInputRef}
            type="file"
            multiple
            className="hidden"
            onChange={(e) => handleFileUpload(e.target.files)}
          />

          <div className="flex flex-col items-center justify-center gap-2">
            <div className="p-3 rounded-full bg-primary/10 text-primary">
              <UploadCloud className={`w-7 h-7 ${isUploading ? 'animate-bounce' : ''}`} />
            </div>
            <div>
              <p className="text-sm font-semibold text-foreground">
                {isUploading ? 'Uploading files...' : 'Click to select or drag & drop dummy test files here'}
              </p>
              <p className="text-xs text-muted-foreground mt-0.5">
                Supports PDFs, images (PNG, JPG), documents (DOCX, TXT), CSVs, JSON, ZIPs, and any files needed for test cases.
              </p>
            </div>
          </div>
        </div>

        {/* Optional Subpath Specification */}
        <div className="mt-3 flex items-center gap-3 text-xs text-muted-foreground">
          <FolderOpen className="w-4 h-4 text-muted-foreground" />
          <span>Upload into subfolder (optional):</span>
          <input
            type="text"
            value={subpath}
            onChange={(e) => setSubpath(e.target.value)}
            placeholder="e.g. documents or invoices"
            className="px-2.5 py-1 bg-background border border-border rounded text-xs font-mono text-foreground focus:outline-none focus:border-primary w-48"
          />
          <span className="text-[11px] text-muted-foreground/70">
            {subpath ? `(files will be saved to resources/${subpath.trim()}/...)` : '(files will be saved to resources/...)'}
          </span>
        </div>
      </div>

      {/* Resources Table & Search */}
      <div className={`p-6 ${ds.card.base}`}>
        <TopCardHighlight />
        <div className="flex flex-col sm:flex-row items-start sm:items-center justify-between gap-3 mb-4">
          <div className="flex items-center gap-2">
            <h3 className="text-sm font-mono font-semibold uppercase tracking-wider text-foreground">
              Available Test Files ({filteredResources.length})
            </h3>
          </div>
          <div className="relative w-full sm:w-64">
            <Search className="w-3.5 h-3.5 absolute left-3 top-1/2 -translate-y-1/2 text-muted-foreground" />
            <input
              type="text"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder="Search files..."
              className="w-full pl-8 pr-3 py-1.5 bg-background border border-border rounded-lg text-xs text-foreground placeholder-muted-foreground/60 focus:outline-none focus:border-primary"
            />
          </div>
        </div>

        {isLoading ? (
          <div className="py-12 text-center text-xs text-muted-foreground flex items-center justify-center gap-2">
            <RefreshCw className="w-4 h-4 animate-spin text-primary" />
            <span>Scanning project resources...</span>
          </div>
        ) : filteredResources.length === 0 ? (
          <div className="py-12 text-center rounded-xl bg-background/50 border border-border/60">
            <HardDrive className="w-8 h-8 text-muted-foreground/40 mx-auto mb-2" />
            <p className="text-sm font-medium text-foreground">No test resource files found</p>
            <p className="text-xs text-muted-foreground mt-1 max-w-md mx-auto">
              Upload dummy files above to make them available in the Test Case editor for <code className="text-primary font-mono">UPLOAD_FILE</code> and <code className="text-primary font-mono">SELECT_FILE_CHOOSER</code> steps.
            </p>
          </div>
        ) : (
          <div className="overflow-x-auto rounded-xl border border-border/70">
            <table className="w-full text-left text-xs">
              <thead className="bg-card/90 border-b border-border text-muted-foreground font-mono uppercase text-[10.5px]">
                <tr>
                  <th className="py-2.5 px-4">File Name</th>
                  <th className="py-2.5 px-4">Relative Path</th>
                  <th className="py-2.5 px-4">Size</th>
                  <th className="py-2.5 px-4">Last Modified</th>
                  <th className="py-2.5 px-4 text-right">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-border/50">
                {filteredResources.map((res) => (
                  <tr key={res.relativePath} className="hover:bg-card/40 transition-colors">
                    <td className="py-2.5 px-4">
                      <div className="flex items-center gap-2.5">
                        {getFileIcon(res.extension)}
                        <span className="font-medium text-foreground font-mono">{res.name}</span>
                      </div>
                    </td>
                    <td className="py-2.5 px-4 font-mono text-muted-foreground">
                      <div className="flex items-center gap-2">
                        <span className="bg-background px-2 py-0.5 rounded border border-border/60 text-foreground">
                          {res.relativePath}
                        </span>
                        <button
                          onClick={() => handleCopyPath(res.relativePath)}
                          className="p-1 rounded hover:bg-card text-muted-foreground hover:text-foreground transition-colors"
                          title="Copy relative path"
                        >
                          {copiedPath === res.relativePath ? (
                            <Check className="w-3.5 h-3.5 text-emerald-400" />
                          ) : (
                            <Copy className="w-3.5 h-3.5" />
                          )}
                        </button>
                      </div>
                    </td>
                    <td className="py-2.5 px-4 font-mono text-muted-foreground">
                      {formatFileSize(res.size)}
                    </td>
                    <td className="py-2.5 px-4 text-muted-foreground">
                      {new Date(res.lastModified).toLocaleString()}
                    </td>
                    <td className="py-2.5 px-4 text-right">
                      <div className="flex items-center justify-end gap-1.5">
                        <a
                          href={api.getProjectResourceDownloadUrl(projectId, res.relativePath)}
                          download={res.name}
                          className="p-1.5 rounded-lg border border-border/80 bg-background/60 hover:bg-background text-muted-foreground hover:text-foreground transition-colors"
                          title="Download resource file"
                        >
                          <Download className="w-3.5 h-3.5" />
                        </a>
                        <button
                          onClick={() => handleDelete(res.relativePath)}
                          className="p-1.5 rounded-lg border border-border/80 bg-background/60 hover:bg-destructive/10 text-muted-foreground hover:text-destructive transition-colors"
                          title="Delete resource file"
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

        <div className="mt-4 flex items-center gap-2 p-3 rounded-lg bg-background/60 border border-border/60 text-xs text-muted-foreground">
          <Info className="w-4 h-4 text-primary flex-shrink-0" />
          <span>
            <strong>Tip:</strong> In the Test Case editor, any <code className="text-primary font-mono">UPLOAD_FILE</code> or <code className="text-primary font-mono">SELECT_FILE_CHOOSER</code> step will now offer a dropdown menu to directly choose from these uploaded files.
          </span>
        </div>
      </div>
    </div>
  );
};
