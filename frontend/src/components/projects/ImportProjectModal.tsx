import React, { useState, useEffect } from 'react';
import { useNavigate } from 'react-router-dom';
import {
  X,
  Download,
  GitBranch,
  Archive,
  AlertCircle,
  AlertTriangle,
  Lock,
  Upload,
  CheckCircle2,
  ExternalLink,
  RefreshCw,
  FolderCheck,
  Info,
  Trash2,
} from 'lucide-react';
import { api } from '../../api/client';
import { getUserFriendlyError } from '../../utils/errorHandler';
import { ProjectSummary, InspectDestinationResponse } from '../../types';

interface ImportProjectModalProps {
  isOpen: boolean;
  onClose: () => void;
  onProjectImported: (project: ProjectSummary) => void;
}

export const ImportProjectModal: React.FC<ImportProjectModalProps> = ({
  isOpen,
  onClose,
  onProjectImported,
}) => {
  const navigate = useNavigate();
  const [activeTab, setActiveTab] = useState<'GIT' | 'ZIP'>('GIT');

  // Git URL tab state
  const [gitName, setGitName] = useState('');
  const [gitLocation, setGitLocation] = useState('');
  const [remoteUrl, setRemoteUrl] = useState('');
  const [branchOrTag, setBranchOrTag] = useState('');
  const [username, setUsername] = useState('');
  const [token, setToken] = useState('');
  const [saveCredentials, setSaveCredentials] = useState(false);

  // Destination inspection state
  const [destinationInspection, setDestinationInspection] = useState<InspectDestinationResponse | null>(null);
  const [isInspecting, setIsInspecting] = useState(false);

  // ZIP tab state
  const [zipName, setZipName] = useState('');
  const [zipLocation, setZipLocation] = useState('');
  const [selectedFile, setSelectedFile] = useState<File | null>(null);

  const [isLoadingDefaultWs, setIsLoadingDefaultWs] = useState(false);
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [hasManuallyEditedName, setHasManuallyEditedName] = useState(false);
  const [showOverwriteConfirm, setShowOverwriteConfirm] = useState(false);

  useEffect(() => {
    if (isOpen) {
      setActiveTab('GIT');
      setGitName('');
      setRemoteUrl('');
      setBranchOrTag('');
      setUsername('');
      setToken('');
      setSaveCredentials(false);
      setHasManuallyEditedName(false);
      setShowOverwriteConfirm(false);

      setZipName('');
      setSelectedFile(null);
      setErrorMessage(null);
      setDestinationInspection(null);

      setIsLoadingDefaultWs(true);
      api.getDefaultWorkspace()
        .then((cfg) => {
          if (cfg && cfg.defaultLocation) {
            setGitLocation(cfg.defaultLocation);
            setZipLocation(cfg.defaultLocation);
          }
        })
        .catch(() => {})
        .finally(() => {
          setIsLoadingDefaultWs(false);
        });
    }
  }, [isOpen]);

  // Debounced destination inspection effect
  useEffect(() => {
    if (!isOpen || activeTab !== 'GIT' || !gitName.trim()) {
      setDestinationInspection(null);
      setIsInspecting(false);
      return;
    }

    const timer = setTimeout(() => {
      setIsInspecting(true);
      api.inspectImportDestination({
        name: gitName.trim(),
        location: gitLocation.trim() || undefined,
        remoteUrl: remoteUrl.trim() || undefined,
        branchOrTag: branchOrTag.trim() || undefined,
        username: username.trim() || undefined,
        token: token.trim() || undefined,
      })
        .then((res) => {
          setDestinationInspection(res);
        })
        .catch((err) => {
          console.warn('Inspection failed:', err);
          setDestinationInspection(null);
        })
        .finally(() => {
          setIsInspecting(false);
        });
    }, 350);

    return () => clearTimeout(timer);
  }, [isOpen, activeTab, gitName, gitLocation, remoteUrl, branchOrTag, username, token]);

  if (!isOpen) return null;

  // Derive project name from remote URL
  const handleRemoteUrlChange = (url: string) => {
    setRemoteUrl(url);
    if (!hasManuallyEditedName && url.trim()) {
      try {
        const cleaned = url.trim().replace(/\.git$/, '');
        const lastPart = cleaned.split('/').pop();
        if (lastPart && /^[a-zA-Z0-9_-]+$/.test(lastPart)) {
          setGitName(lastPart);
        }
      } catch {}
    }
  };

  // Derive project name from ZIP filename
  const handleFileChange = (e: React.ChangeEvent<HTMLInputElement>) => {
    if (e.target.files && e.target.files[0]) {
      const file = e.target.files[0];
      setSelectedFile(file);
      if (!zipName.trim()) {
        const baseName = file.name.replace(/\.zip$/i, '');
        if (baseName && /^[a-zA-Z0-9_-]+$/.test(baseName)) {
          setZipName(baseName);
        }
      }
    }
  };

  const handleGitSubmit = async (
    e?: React.FormEvent,
    reuseExisting = false,
    overwriteExisting = false
  ) => {
    if (e) e.preventDefault();
    setErrorMessage(null);

    if (!gitName.trim()) {
      setErrorMessage('Project name is required');
      return;
    }
    if (!reuseExisting && !remoteUrl.trim()) {
      setErrorMessage('Remote repository URL is required');
      return;
    }

    // If an existing unregistered directory is detected, and user hasn't chosen reuse or confirmed overwrite, prompt first
    if (
      !reuseExisting &&
      !overwriteExisting &&
      destinationInspection?.directoryExists &&
      !destinationInspection?.registered
    ) {
      setShowOverwriteConfirm(true);
      return;
    }

    setIsSubmitting(true);
    try {
      const imported = await api.importProjectFromGit({
        name: gitName.trim(),
        location: gitLocation.trim() || undefined,
        remoteUrl: remoteUrl.trim(),
        branchOrTag: branchOrTag.trim() || undefined,
        username: username.trim() || undefined,
        token: token.trim() || undefined,
        saveCredentials,
        reuseExisting,
        overwriteExisting,
      });

      onProjectImported(imported);
      onClose();
    } catch (err: unknown) {
      setErrorMessage(
        getUserFriendlyError(
          err,
          reuseExisting
            ? 'Unable to reuse the existing project directory. Please verify the path and try again.'
            : overwriteExisting
            ? 'Unable to overwrite the directory and import from Git. Please check the repository details.'
            : 'Unable to import project from Git. Please check the repository URL and credentials.',
          'ImportProjectModal.importFromGit',
        ),
      );
    } finally {
      setIsSubmitting(false);
    }
  };

  const handleZipSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setErrorMessage(null);

    if (!zipName.trim()) {
      setErrorMessage('Project name is required');
      return;
    }
    if (!selectedFile) {
      setErrorMessage('Please select a .zip archive file to import');
      return;
    }

    setIsSubmitting(true);
    try {
      const imported = await api.importProjectFromZip(
        selectedFile,
        zipName.trim(),
        zipLocation.trim() || undefined
      );

      onProjectImported(imported);
      onClose();
    } catch (err: unknown) {
      setErrorMessage(
        getUserFriendlyError(
          err,
          'Unable to import project from the ZIP archive. Please verify the file and try again.',
          'ImportProjectModal.importFromZip',
        ),
      );
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/60 backdrop-blur-sm animate-fadeIn">
      <div className="relative w-full max-w-xl bg-[var(--surface-card)] border border-border rounded-2xl shadow-2xl p-6 text-foreground max-h-[90vh] overflow-y-auto">
        <button
          onClick={onClose}
          disabled={isSubmitting}
          className="absolute top-4 right-4 p-1 rounded-lg text-muted-foreground hover:text-foreground hover:bg-surface-raised transition-colors"
          aria-label="Close"
        >
          <X className="w-5 h-5" />
        </button>

        <div className="flex items-center gap-3 mb-6 pb-4 border-b border-border">
          <div className="p-2.5 rounded-xl bg-purple-500/10 border border-purple-500/20 text-purple-400">
            <Download className="w-6 h-6" />
          </div>
          <div>
            <h2 className="text-lg font-bold text-foreground tracking-tight">Import Existing Project</h2>
            <p className="text-xs text-muted-foreground">
              Clone from a Git repository or upload an exported project ZIP archive.
            </p>
          </div>
        </div>

        {/* Tab selection */}
        <div className="flex gap-2 p-1 bg-[var(--surface-card)] rounded-xl mb-5 border border-border">
          <button
            type="button"
            onClick={() => setActiveTab('GIT')}
            className={`flex-1 py-2 px-3 rounded-lg text-xs font-semibold flex items-center justify-center gap-2 transition-all ${
              activeTab === 'GIT'
                ? 'bg-purple-600 text-white shadow-sm'
                : 'text-muted-foreground hover:text-foreground'
            }`}
          >
            <GitBranch className="w-4 h-4" />
            <span>From Git URL</span>
          </button>
          <button
            type="button"
            onClick={() => setActiveTab('ZIP')}
            className={`flex-1 py-2 px-3 rounded-lg text-xs font-semibold flex items-center justify-center gap-2 transition-all ${
              activeTab === 'ZIP'
                ? 'bg-purple-600 text-white shadow-sm'
                : 'text-muted-foreground hover:text-foreground'
            }`}
          >
            <Archive className="w-4 h-4" />
            <span>From ZIP Archive</span>
          </button>
        </div>

        {errorMessage && (
          <div className="mb-5 p-3.5 rounded-xl bg-red-500/10 border border-red-500/20 text-red-700 dark:text-red-300 text-xs flex items-center gap-2.5">
            <AlertCircle className="w-4 h-4 text-red-400 shrink-0" />
            <span>{errorMessage}</span>
          </div>
        )}

        {/* Tab 1: Git URL */}
        {activeTab === 'GIT' && (
          <form onSubmit={handleGitSubmit} className="space-y-4">
            <div>
              <label className="block text-[11px] font-semibold text-foreground uppercase tracking-wider mb-1">
                Remote Repository URL <span className="text-red-400">*</span>
              </label>
              <input
                type="text"
                value={remoteUrl}
                onChange={(e) => handleRemoteUrlChange(e.target.value)}
                placeholder="https://github.com/organization/my-test-project.git"
                disabled={isSubmitting}
                className="w-full px-3.5 py-2 bg-[var(--surface-card)] border border-border rounded-xl text-xs text-foreground placeholder:text-muted-foreground font-mono focus:outline-none focus:border-purple-500 transition-colors"
              />
            </div>

            <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
              <div>
                <label className="block text-[11px] font-semibold text-foreground uppercase tracking-wider mb-1">
                  Project Name <span className="text-red-400">*</span>
                </label>
                <input
                  type="text"
                  value={gitName}
                  onChange={(e) => {
                    setHasManuallyEditedName(true);
                    setGitName(e.target.value);
                  }}
                  placeholder="e.g., MyImportedSuite"
                  disabled={isSubmitting}
                  className="w-full px-3 py-2 bg-[var(--surface-card)] border border-border rounded-xl text-xs text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-purple-500 transition-colors"
                />
              </div>
              <div>
                <label className="block text-[11px] font-semibold text-foreground uppercase tracking-wider mb-1">
                  Branch or Tag <span className="text-muted-foreground font-normal">(optional)</span>
                </label>
                <input
                  type="text"
                  value={branchOrTag}
                  onChange={(e) => setBranchOrTag(e.target.value)}
                  placeholder="e.g., main or v1.0.0"
                  disabled={isSubmitting}
                  className="w-full px-3 py-2 bg-[var(--surface-card)] border border-border rounded-xl text-xs text-foreground font-mono placeholder:text-muted-foreground focus:outline-none focus:border-purple-500 transition-colors"
                />
              </div>
            </div>

            <div>
              <label className="block text-[11px] font-semibold text-foreground uppercase tracking-wider mb-1">
                Destination Workspace Location
              </label>
              <input
                type="text"
                value={gitLocation}
                onChange={(e) => setGitLocation(e.target.value)}
                placeholder={isLoadingDefaultWs ? 'Loading safe default workspace...' : 'e.g., /Users/shivam/openautomate-workspace'}
                disabled={isSubmitting || isLoadingDefaultWs}
                className="w-full px-3.5 py-1.5 bg-[var(--surface-card)] border border-border rounded-xl text-xs text-foreground font-mono focus:outline-none focus:border-purple-500 transition-colors"
              />
            </div>

            {/* Optional credentials */}
            <div className="p-3.5 bg-surface-raised/70 border border-border rounded-xl space-y-3">
              <span className="text-[11px] font-semibold text-foreground uppercase tracking-wider flex items-center gap-1.5">
                <Lock className="w-3.5 h-3.5 text-purple-400" />
                <span>Authentication (Required for private repositories)</span>
              </span>

              <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
                <div>
                  <input
                    type="text"
                    value={username}
                    onChange={(e) => setUsername(e.target.value)}
                    placeholder="Username / Token ID"
                    disabled={isSubmitting}
                    className="w-full px-3 py-1.5 bg-[var(--surface-card)] border border-border rounded-lg text-xs text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-purple-500"
                  />
                </div>
                <div>
                  <input
                    type="password"
                    value={token}
                    onChange={(e) => setToken(e.target.value)}
                    placeholder="Personal Access Token / Password"
                    disabled={isSubmitting}
                    className="w-full px-3 py-1.5 bg-[var(--surface-card)] border border-border rounded-lg text-xs text-foreground font-mono placeholder:text-muted-foreground focus:outline-none focus:border-purple-500"
                  />
                </div>
              </div>

              <div className="flex items-start gap-2 pt-1">
                <input
                  type="checkbox"
                  id="importSaveCredsCheck"
                  checked={saveCredentials}
                  onChange={(e) => setSaveCredentials(e.target.checked)}
                  disabled={!token.trim()}
                  className="mt-0.5 rounded border-border bg-[var(--surface-card)] text-purple-600 focus:ring-purple-500"
                />
                <label htmlFor="importSaveCredsCheck" className="text-[11px] text-foreground cursor-pointer">
                  <span className="font-semibold text-foreground">Save credentials securely for future Git operations</span>
                  <p className="text-muted-foreground">Encrypted using AES-256-GCM. Tokens are never exposed in plaintext.</p>
                </label>
              </div>
            </div>

            {/* Destination conflict & HEAD comparison inspection */}
            {isInspecting && (
              <div className="p-3 bg-surface-raised/70 border border-border rounded-xl flex items-center gap-2 text-xs text-muted-foreground">
                <RefreshCw className="w-3.5 h-3.5 animate-spin text-purple-400" />
                <span>Checking destination workspace and comparing repository HEAD...</span>
              </div>
            )}

            {destinationInspection && destinationInspection.directoryExists && (
              <div className="space-y-2.5 animate-fadeIn">
                {/* Case 1: Already registered in OpenAutomate */}
                {destinationInspection.registered && (
                  <div className="p-3.5 bg-brand-500/10 border border-brand-500/25 rounded-xl flex flex-col sm:flex-row sm:items-center justify-between gap-3 text-xs text-brand-800 dark:text-brand-200">
                    <div>
                      <span className="font-bold text-foreground flex items-center gap-1.5">
                        <FolderCheck className="w-4 h-4 text-brand-400" />
                        <span>Project Already Registered</span>
                      </span>
                      <p className="text-brand-800 dark:text-brand-200/80 mt-0.5">
                        A project named '{destinationInspection.registeredProjectName}' is already registered in OpenAutomate at this location.
                      </p>
                    </div>
                    {destinationInspection.registeredProjectId && (
                      <button
                        type="button"
                        onClick={() => {
                          onClose();
                          navigate(`/workspace/${destinationInspection.registeredProjectId}`);
                        }}
                        className="self-start sm:self-auto px-3.5 py-1.5 bg-brand-600 hover:bg-brand-500 text-white rounded-lg font-semibold text-xs transition-colors flex items-center gap-1.5 shadow-sm"
                      >
                        <ExternalLink className="w-3.5 h-3.5" />
                        <span>Open Workspace</span>
                      </button>
                    )}
                  </div>
                )}

                {/* Case 2: Unregistered valid project directory available for reuse */}
                {!destinationInspection.registered && destinationInspection.validProject && (
                  <div className="p-3.5 bg-purple-500/10 border border-purple-500/25 rounded-xl space-y-2.5 text-xs text-purple-800 dark:text-purple-200">
                    <div className="flex items-center justify-between gap-2">
                      <span className="font-bold text-foreground flex items-center gap-1.5">
                        <GitBranch className="w-4 h-4 text-purple-400" />
                        <span>Existing Project Directory Found</span>
                      </span>
                      <span className="text-[10px] uppercase font-mono px-2 py-0.5 rounded bg-purple-500/20 text-purple-700 dark:text-purple-300">
                        Can Reuse Local State
                      </span>
                    </div>

                    <p className="text-purple-800 dark:text-purple-200/80 leading-relaxed">
                      A valid project directory was found at <code className="text-foreground font-mono">{destinationInspection.targetPath}</code>. You can reuse this project keeping its existing local state.
                    </p>

                    {/* HEAD Comparison Results */}
                    {destinationInspection.headComparison && (
                      <div className="mt-2 pt-2 border-t border-purple-500/20 space-y-1.5">
                        {destinationInspection.headComparison.status === 'MATCH' && (
                          <div className="flex items-center gap-2 text-emerald-700 dark:text-emerald-300 font-medium">
                            <CheckCircle2 className="w-4 h-4 text-emerald-400 flex-shrink-0" />
                            <span>
                              Existing local version and remote repository point to the same commit (
                              <code className="font-mono text-foreground">{destinationInspection.headComparison.localHeadAbbreviated}</code>).
                            </span>
                          </div>
                        )}

                        {destinationInspection.headComparison.status === 'DIFFER' && (
                          <div className="space-y-1.5">
                            <div className="flex items-start gap-2 text-amber-700 dark:text-amber-300">
                              <AlertTriangle className="w-4 h-4 text-amber-400 flex-shrink-0 mt-0.5" />
                              <span className="leading-relaxed font-medium">
                                The existing project and the selected remote repository are at different commits. Reusing the existing project will keep its current local state. Review the differences before proceeding if you intended to use the remote version.
                              </span>
                            </div>
                            <div className="flex items-center gap-2 pt-1 font-mono text-[11px]">
                              <span className="px-2 py-0.5 bg-[var(--surface-card)] border border-border rounded text-foreground">
                                Local HEAD: <strong className="text-foreground">{destinationInspection.headComparison.localHeadAbbreviated}</strong>
                              </span>
                              <span className="px-2 py-0.5 bg-[var(--surface-card)] border border-border rounded text-foreground">
                                Remote HEAD: <strong className="text-purple-700 dark:text-purple-300">{destinationInspection.headComparison.remoteHeadAbbreviated}</strong>
                              </span>
                            </div>
                          </div>
                        )}

                        {destinationInspection.headComparison.status === 'REMOTE_UNAVAILABLE' && (
                          <div className="flex items-center gap-2 text-muted-foreground text-[11px]">
                            <Info className="w-3.5 h-3.5 text-muted-foreground flex-shrink-0" />
                            <span>Remote commit comparison unavailable ({destinationInspection.headComparison.message}).</span>
                          </div>
                        )}
                      </div>
                    )}

                    <div className="pt-1 flex items-center gap-2.5 flex-wrap">
                      <button
                        type="button"
                        onClick={(e) => handleGitSubmit(e, true)}
                        disabled={isSubmitting}
                        className="px-3.5 py-1.5 bg-purple-600 hover:bg-purple-500 text-white rounded-lg font-bold text-xs transition-colors flex items-center gap-1.5 shadow-sm disabled:opacity-50"
                      >
                        <FolderCheck className="w-3.5 h-3.5" />
                        <span>Reuse Existing Directory &amp; Register</span>
                      </button>
                      <button
                        type="button"
                        onClick={() => setShowOverwriteConfirm(true)}
                        disabled={isSubmitting}
                        className="px-3 py-1.5 bg-[var(--surface-card)] hover:bg-red-500/15 border border-border hover:border-red-500/30 text-foreground hover:text-red-700 dark:text-red-300 rounded-lg font-semibold text-xs transition-colors flex items-center gap-1.5 disabled:opacity-50"
                        title="Delete existing files and clone fresh from Git"
                      >
                        <Trash2 className="w-3.5 h-3.5" />
                        <span>Delete &amp; Clone Fresh</span>
                      </button>
                    </div>
                  </div>
                )}

                {/* Case 3: Invalid / non-project directory conflict */}
                {!destinationInspection.registered && !destinationInspection.validProject && (
                  <div className="p-3.5 bg-amber-500/10 border border-amber-500/25 rounded-xl text-xs text-amber-800 dark:text-amber-200 space-y-2.5">
                    <div className="flex items-start gap-2">
                      <AlertCircle className="w-4 h-4 text-amber-400 flex-shrink-0 mt-0.5" />
                      <div>
                        <p className="font-semibold text-foreground">Existing directory found at destination</p>
                        <p className="text-amber-800 dark:text-amber-200/80 mt-0.5 leading-relaxed">
                          A directory or file already exists at <code className="font-mono text-foreground">{destinationInspection.targetPath}</code>. You can delete it to perform a fresh clone from Git.
                        </p>
                      </div>
                    </div>
                    <div className="pt-1">
                      <button
                        type="button"
                        onClick={() => setShowOverwriteConfirm(true)}
                        disabled={isSubmitting}
                        className="px-3.5 py-1.5 bg-red-600/80 hover:bg-red-600 text-white rounded-lg font-semibold text-xs transition-colors flex items-center gap-1.5 shadow-sm"
                      >
                        <Trash2 className="w-3.5 h-3.5" />
                        <span>Delete Existing &amp; Clone Fresh</span>
                      </button>
                    </div>
                  </div>
                )}
              </div>
            )}

            <div className="flex items-center justify-end gap-3 pt-3 border-t border-border">
              <button
                type="button"
                onClick={onClose}
                disabled={isSubmitting}
                className="px-4 py-2 bg-surface-raised hover:bg-surface-raised text-foreground text-xs font-semibold rounded-xl transition-colors"
              >
                Cancel
              </button>
              <button
                type="submit"
                disabled={
                  isSubmitting ||
                  destinationInspection?.registered
                }
                className="px-5 py-2 bg-purple-600 hover:bg-purple-500 text-white text-xs font-bold rounded-xl transition-colors shadow-sm flex items-center gap-1.5 disabled:opacity-50"
              >
                {isSubmitting ? (
                  <span>Cloning &amp; Importing...</span>
                ) : (
                  <>
                    <Download className="w-4 h-4" />
                    <span>Import from Git</span>
                  </>
                )}
              </button>
            </div>
          </form>
        )}

        {/* Tab 2: ZIP Archive */}
        {activeTab === 'ZIP' && (
          <form onSubmit={handleZipSubmit} className="space-y-4">
            {/* File Upload Area */}
            <div>
              <label className="block text-[11px] font-semibold text-foreground uppercase tracking-wider mb-1.5">
                Upload Project ZIP Archive <span className="text-red-400">*</span>
              </label>
              <label
                className={`flex flex-col items-center justify-center p-6 border-2 border-dashed rounded-xl cursor-pointer transition-colors ${
                  selectedFile
                    ? 'border-purple-500/60 bg-purple-500/10'
                    : 'border-border hover:border-border bg-surface-raised/70'
                }`}
              >
                <Upload className="w-8 h-8 text-purple-400 mb-2" />
                <span className="text-xs font-medium text-foreground">
                  {selectedFile ? selectedFile.name : 'Click to select or drag and drop a .zip project file'}
                </span>
                <span className="text-[11px] text-muted-foreground mt-1">
                  {selectedFile ? `${(selectedFile.size / (1024 * 1024)).toFixed(2)} MB` : 'Up to 100MB compressed'}
                </span>
                <input
                  type="file"
                  accept=".zip"
                  onChange={handleFileChange}
                  className="hidden"
                  disabled={isSubmitting}
                />
              </label>
            </div>

            <div>
              <label className="block text-[11px] font-semibold text-foreground uppercase tracking-wider mb-1">
                Project Name <span className="text-red-400">*</span>
              </label>
              <input
                type="text"
                value={zipName}
                onChange={(e) => setZipName(e.target.value)}
                placeholder="e.g., ImportedArchiveSuite"
                disabled={isSubmitting}
                className="w-full px-3.5 py-2 bg-[var(--surface-card)] border border-border rounded-xl text-xs text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-purple-500 transition-colors"
              />
            </div>

            <div>
              <label className="block text-[11px] font-semibold text-foreground uppercase tracking-wider mb-1">
                Destination Workspace Location
              </label>
              <input
                type="text"
                value={zipLocation}
                onChange={(e) => setZipLocation(e.target.value)}
                placeholder={isLoadingDefaultWs ? 'Loading safe default workspace...' : 'e.g., /Users/shivam/openautomate-workspace'}
                disabled={isSubmitting || isLoadingDefaultWs}
                className="w-full px-3.5 py-1.5 bg-[var(--surface-card)] border border-border rounded-xl text-xs text-foreground font-mono focus:outline-none focus:border-purple-500 transition-colors"
              />
            </div>

            <div className="p-3 bg-surface-raised/70 border border-border rounded-xl">
              <p className="text-[11px] text-muted-foreground">
                The archive will be extracted into a new managed project directory with path traversal protection. If the ZIP contains a <code className="text-foreground">.git</code> folder, history is preserved; otherwise a new local Git repository is initialized.
              </p>
            </div>

            <div className="flex items-center justify-end gap-3 pt-3 border-t border-border">
              <button
                type="button"
                onClick={onClose}
                disabled={isSubmitting}
                className="px-4 py-2 bg-surface-raised hover:bg-surface-raised text-foreground text-xs font-semibold rounded-xl transition-colors"
              >
                Cancel
              </button>
              <button
                type="submit"
                disabled={isSubmitting || !selectedFile}
                className="px-5 py-2 bg-purple-600 hover:bg-purple-500 text-white text-xs font-bold rounded-xl transition-colors shadow-sm flex items-center gap-1.5 disabled:opacity-50"
              >
                {isSubmitting ? (
                  <span>Extracting &amp; Importing...</span>
                ) : (
                  <>
                    <Archive className="w-4 h-4" />
                    <span>Extract &amp; Import</span>
                  </>
                )}
              </button>
            </div>
          </form>
        )}
      </div>

      {/* Overwrite & Fresh Clone Confirmation Modal */}
      {showOverwriteConfirm && (
        <div className="fixed inset-0 z-[60] flex items-center justify-center p-4 bg-black/75 backdrop-blur-sm animate-fadeIn">
          <div className="relative w-full max-w-md bg-[var(--surface-card)] border border-amber-500/30 rounded-2xl shadow-2xl p-6 text-foreground animate-scaleIn">
            <button
              type="button"
              onClick={() => setShowOverwriteConfirm(false)}
              disabled={isSubmitting}
              className="absolute top-4 right-4 p-1 rounded-lg text-muted-foreground hover:text-foreground hover:bg-surface-raised transition-colors"
              aria-label="Close"
            >
              <X className="w-4 h-4" />
            </button>

            <div className="flex items-center gap-3 mb-4">
              <div className="p-2.5 rounded-xl bg-amber-500/10 border border-amber-500/20 text-amber-400">
                <AlertTriangle className="w-5 h-5" />
              </div>
              <div>
                <h3 className="text-sm font-bold text-foreground tracking-tight">
                  Delete Existing Files &amp; Clone Fresh?
                </h3>
                <p className="text-[11px] text-muted-foreground">
                  Directory conflict detected on disk
                </p>
              </div>
            </div>

            <div className="space-y-3 text-xs text-foreground">
              <p>
                An existing directory was found on disk at:
              </p>
              <div className="p-2.5 bg-[var(--surface-card-muted)] border border-border rounded-xl font-mono text-[11px] text-amber-700 dark:text-amber-300 break-all select-all">
                {destinationInspection?.targetPath || `${gitLocation}/${gitName}`}
              </div>
              <p>
                Proceeding will <strong className="text-red-400 font-semibold">permanently delete all existing files and folders</strong> in this directory from your machine, and clone a fresh copy from Git:
              </p>
              {remoteUrl && (
                <div className="p-2.5 bg-[var(--surface-card-muted)] border border-border rounded-xl font-mono text-[11px] text-purple-700 dark:text-purple-300 break-all select-all">
                  {remoteUrl}
                </div>
              )}
              <p className="text-[11px] text-muted-foreground italic">
                This action cannot be undone.
              </p>
            </div>

            <div className="flex items-center justify-end gap-2.5 mt-6 pt-4 border-t border-border">
              <button
                type="button"
                onClick={() => setShowOverwriteConfirm(false)}
                disabled={isSubmitting}
                className="px-4 py-2 bg-surface-raised hover:bg-surface-raised text-foreground text-xs font-semibold rounded-xl transition-colors cursor-pointer"
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={() => {
                  setShowOverwriteConfirm(false);
                  handleGitSubmit(undefined, false, true);
                }}
                disabled={isSubmitting}
                className="px-4 py-2 bg-red-600 hover:bg-red-500 text-white text-xs font-bold rounded-xl transition-colors shadow-sm flex items-center gap-1.5 cursor-pointer disabled:opacity-50"
              >
                <Trash2 className="w-3.5 h-3.5" />
                <span>Delete &amp; Clone Fresh</span>
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
