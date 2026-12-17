import React, { useState, useEffect } from 'react';
import { X, FolderPlus, AlertCircle, Check, GitBranch, Globe, Clock } from 'lucide-react';
import { api, ApiClientError } from '../../api/client';
import { getUserFriendlyError } from '../../utils/errorHandler';
import { ProjectSummary, ProjectType, GitInitOption } from '../../types';
import { useToast } from '../../context/ToastContext';

interface CreateProjectModalProps {
  isOpen: boolean;
  onClose: () => void;
  onProjectCreated: (project: ProjectSummary) => void;
}

export const CreateProjectModal: React.FC<CreateProjectModalProps> = ({
  isOpen,
  onClose,
  onProjectCreated,
}) => {
  const toast = useToast();
  const [name, setName] = useState('');
  const [location, setLocation] = useState('');
  const [description, setDescription] = useState('');
  const [projectType] = useState<ProjectType>('WEB');

  // Git Setup Options
  const [gitOption, setGitOption] = useState<GitInitOption>('INIT_LOCAL');
  const [initialBranch, setInitialBranch] = useState('main');
  const [remoteUrl, setRemoteUrl] = useState('');
  const [remoteName, setRemoteName] = useState('origin');
  const [syncUsername, setSyncUsername] = useState('');
  const [syncToken, setSyncToken] = useState('');
  const [saveCredentials, setSaveCredentials] = useState(false);

  const [isLoadingDefaultWs, setIsLoadingDefaultWs] = useState(false);
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});

  useEffect(() => {
    if (isOpen) {
      setName('');
      setDescription('');
      setGitOption('INIT_LOCAL');
      setInitialBranch('main');
      setRemoteUrl('');
      setRemoteName('origin');
      setSyncUsername('');
      setSyncToken('');
      setSaveCredentials(false);
      setErrorMessage(null);
      setFieldErrors({});

      setIsLoadingDefaultWs(true);
      api.getDefaultWorkspace()
        .then((cfg) => {
          if (cfg && cfg.defaultLocation) {
            setLocation(cfg.defaultLocation);
          }
        })
        .catch(() => {})
        .finally(() => {
          setIsLoadingDefaultWs(false);
        });
    }
  }, [isOpen]);

  if (!isOpen) return null;

  const validate = (): boolean => {
    const errors: Record<string, string> = {};
    const trimmed = name.trim();

    if (!trimmed) {
      errors.name = 'Project name is required';
    } else if (trimmed.length > 64) {
      errors.name = 'Project name cannot exceed 64 characters';
    } else if (!/^[a-zA-Z0-9_-][a-zA-Z0-9_ -]{0,63}$/.test(trimmed)) {
      errors.name = 'Name must contain only letters, numbers, hyphens, underscores, or spaces, and cannot start with space';
    }

    if (description.length > 500) {
      errors.description = 'Description cannot exceed 500 characters';
    }

    if (gitOption === 'CONNECT_REMOTE') {
      if (!remoteUrl.trim()) {
        errors.remoteUrl = 'Remote repository URL is required when connecting a remote';
      }
    }

    setFieldErrors(errors);
    return Object.keys(errors).length === 0;
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setErrorMessage(null);

    if (!validate()) {
      return;
    }

    setIsSubmitting(true);
    try {
      const created = await api.createProject({
        name: name.trim(),
        location: location.trim() ? location.trim() : undefined,
        description: description.trim() ? description.trim() : undefined,
        projectType,
        gitOption,
        initialBranch: initialBranch.trim() || 'main',
        remoteUrl: gitOption === 'CONNECT_REMOTE' ? remoteUrl.trim() : undefined,
        remoteName: gitOption === 'CONNECT_REMOTE' ? (remoteName.trim() || 'origin') : undefined,
        syncUsername: gitOption === 'CONNECT_REMOTE' && syncUsername.trim() ? syncUsername.trim() : undefined,
        syncToken: gitOption === 'CONNECT_REMOTE' && syncToken.trim() ? syncToken.trim() : undefined,
        saveCredentials: gitOption === 'CONNECT_REMOTE' ? saveCredentials : false,
      });

      toast.success(`Project "${created.name}" created.`, 'Project Created');
      onProjectCreated(created);
      onClose();
    } catch (err: unknown) {
      const msg = getUserFriendlyError(
        err,
        'Unable to create project. Please check your inputs and try again.',
        'CreateProjectModal.createProject',
      );
      setErrorMessage(msg);
      if (err instanceof ApiClientError && err.apiError?.validationErrors) {
        setFieldErrors(err.apiError.validationErrors);
      }
      toast.error(msg, 'Project Creation Failed');
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <div className="fixed inset-0 !mt-0 z-[60] flex items-center justify-center p-4 bg-black/60 backdrop-blur-sm animate-fadeIn">
      <div className="relative w-full max-w-2xl bg-card border border-border rounded-2xl shadow-2xl p-6 text-card-foreground max-h-[90vh] overflow-y-auto oa-modal-enter">
        <button
          onClick={onClose}
          disabled={isSubmitting}
          className="absolute top-4 right-4 p-1 rounded-lg text-muted-foreground hover:text-foreground hover:bg-surface-raised transition-colors"
          aria-label="Close"
        >
          <X className="w-5 h-5" />
        </button>

        <div className="flex items-center gap-3 mb-6 pb-4 border-b border-border">
          <div className="p-2.5 rounded-xl bg-brand-500/10 border border-brand-500/20 text-brand-600 dark:text-brand-400">
            <FolderPlus className="w-6 h-6" />
          </div>
          <div>
            <h2 className="text-lg font-bold text-foreground tracking-tight">Create New Automation Project</h2>
            <p className="text-xs text-muted-foreground">
              Configure project identity, filesystem location, and version control workflow.
            </p>
          </div>
        </div>

        {errorMessage && (
          <div className="mb-5 p-3.5 rounded-xl bg-red-500/10 border border-red-500/25 text-red-700 dark:text-red-300 text-xs flex items-center gap-2.5">
            <AlertCircle className="w-4 h-4 text-red-600 dark:text-red-400 shrink-0" />
            <span>{errorMessage}</span>
          </div>
        )}

        <form onSubmit={handleSubmit} className="space-y-5">
          {/* Project Name */}
          <div>
            <label htmlFor="projectName" className="block text-xs font-semibold text-foreground/80 uppercase tracking-wider mb-1.5">
              Project Name <span className="text-red-500 dark:text-red-400">*</span>
            </label>
            <input
              id="projectName"
              type="text"
              value={name}
              onChange={(e) => setName(e.target.value)}
              placeholder="e.g., SauceDemo_E2E"
              disabled={isSubmitting}
              className={`w-full px-3.5 py-2.5 bg-surface border rounded-xl text-sm text-foreground placeholder:text-muted-foreground focus:outline-none transition-colors ${
                fieldErrors.name ? 'border-red-500 focus:border-red-500' : 'border-border focus:border-brand-500'
              }`}
            />
            {fieldErrors.name && (
              <p className="mt-1 text-xs text-red-600 dark:text-red-400">{fieldErrors.name}</p>
            )}
          </div>

          {/* Location */}
          <div>
            <label htmlFor="projectLocation" className="block text-xs font-semibold text-foreground/80 uppercase tracking-wider mb-1.5">
              Workspace Location
            </label>
            <input
              id="projectLocation"
              type="text"
              value={location}
              onChange={(e) => setLocation(e.target.value)}
              placeholder={isLoadingDefaultWs ? 'Loading safe default workspace...' : 'e.g., /Users/shivam/openautomate-workspace'}
              disabled={isSubmitting || isLoadingDefaultWs}
              className="w-full px-3.5 py-2 bg-surface border border-border rounded-xl text-xs text-foreground font-mono focus:outline-none focus:border-brand-500 transition-colors"
            />
            <p className="mt-1 text-[11px] text-muted-foreground">
              Project directory will be created inside this workspace directory.
            </p>
          </div>

          {/* Description */}
          <div>
            <label htmlFor="projectDesc" className="block text-xs font-semibold text-foreground/80 uppercase tracking-wider mb-1.5">
              Description <span className="text-muted-foreground text-[11px] normal-case font-normal">(optional)</span>
            </label>
            <textarea
              id="projectDesc"
              value={description}
              onChange={(e) => setDescription(e.target.value)}
              placeholder="Brief description of the test suite objectives..."
              rows={2}
              disabled={isSubmitting}
              className="w-full px-3.5 py-2 bg-surface border border-border rounded-xl text-xs text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-brand-500 transition-colors"
            />
          </div>

          {/* Git Setup Options */}
          <div className="pt-2">
            <label className="block text-xs font-semibold text-foreground/80 uppercase tracking-wider mb-2 flex items-center gap-1.5">
              <GitBranch className="w-3.5 h-3.5 text-brand-600 dark:text-brand-400" />
              <span>Git Version Control Setup</span>
            </label>

            <div className="grid grid-cols-1 md:grid-cols-3 gap-3 mb-3">
              {/* Option A: Local Git */}
              <div
                onClick={() => setGitOption('INIT_LOCAL')}
                className={`p-3.5 rounded-xl border cursor-pointer transition-all ${
                  gitOption === 'INIT_LOCAL'
                    ? 'bg-brand-500/10 border-brand-500/60 shadow-sm shadow-brand-500/10'
                    : 'bg-surface border-border hover:border-border/80'
                }`}
              >
                <div className="flex items-center justify-between mb-1.5">
                  <div className="flex items-center gap-2">
                    <GitBranch className={`w-4 h-4 ${gitOption === 'INIT_LOCAL' ? 'text-brand-600 dark:text-brand-400' : 'text-muted-foreground'}`} />
                    <span className="text-xs font-bold text-foreground">Local Git</span>
                  </div>
                  <span className="text-[10px] px-1.5 py-0.5 rounded bg-brand-500/15 text-brand-700 dark:text-brand-300 font-semibold">Recommended</span>
                </div>
                <p className="text-[11px] text-muted-foreground leading-snug">
                  Initialize local repository on branch main with initial commit. No remote required.
                </p>
              </div>

              {/* Option B: Connect Remote */}
              <div
                onClick={() => setGitOption('CONNECT_REMOTE')}
                className={`p-3.5 rounded-xl border cursor-pointer transition-all ${
                  gitOption === 'CONNECT_REMOTE'
                    ? 'bg-brand-500/10 border-brand-500/60 shadow-sm shadow-brand-500/10'
                    : 'bg-surface border-border hover:border-border/80'
                }`}
              >
                <div className="flex items-center justify-between mb-1.5">
                  <div className="flex items-center gap-2">
                    <Globe className={`w-4 h-4 ${gitOption === 'CONNECT_REMOTE' ? 'text-brand-600 dark:text-brand-400' : 'text-muted-foreground'}`} />
                    <span className="text-xs font-bold text-foreground">Connect Remote</span>
                  </div>
                </div>
                <p className="text-[11px] text-muted-foreground leading-snug">
                  Configure remote URL (origin) and optionally save encrypted credentials.
                </p>
              </div>

              {/* Option C: Configure Later */}
              <div
                onClick={() => setGitOption('DEFERRED')}
                className={`p-3.5 rounded-xl border cursor-pointer transition-all ${
                  gitOption === 'DEFERRED'
                    ? 'bg-brand-500/10 border-brand-500/60 shadow-sm shadow-brand-500/10'
                    : 'bg-surface border-border hover:border-border/80'
                }`}
              >
                <div className="flex items-center justify-between mb-1.5">
                  <div className="flex items-center gap-2">
                    <Clock className={`w-4 h-4 ${gitOption === 'DEFERRED' ? 'text-brand-600 dark:text-brand-400' : 'text-muted-foreground'}`} />
                    <span className="text-xs font-bold text-foreground">Configure Later</span>
                  </div>
                </div>
                <p className="text-[11px] text-muted-foreground leading-snug">
                  Defer Git repository setup. Initialize or connect anytime from the project Git view.
                </p>
              </div>
            </div>

            {/* Sub-panels based on choice */}
            {gitOption === 'INIT_LOCAL' && (
              <div className="p-3 bg-surface border border-border rounded-xl space-y-2">
                <div className="flex items-center justify-between">
                  <span className="text-xs text-foreground/80 font-medium">Default Branch Name:</span>
                  <input
                    type="text"
                    value={initialBranch}
                    onChange={(e) => setInitialBranch(e.target.value)}
                    className="w-32 px-2.5 py-1 bg-background border border-border rounded-lg text-xs font-mono text-foreground focus:outline-none focus:border-brand-500"
                    placeholder="main"
                  />
                </div>
                <p className="text-[11px] text-muted-foreground">
                  Standard OpenAutomate files (<code className="text-foreground/90">automate.yaml</code>, <code className="text-foreground/90">.gitignore</code>) will be created and committed immediately.
                </p>
              </div>
            )}

            {gitOption === 'CONNECT_REMOTE' && (
              <div className="p-3.5 bg-surface border border-border rounded-xl space-y-3 animate-fadeIn">
                <div className="grid grid-cols-1 md:grid-cols-3 gap-3">
                  <div className="md:col-span-2">
                    <label className="block text-[11px] font-semibold text-foreground/80 uppercase tracking-wider mb-1">
                      Remote Repository URL <span className="text-red-500 dark:text-red-400">*</span>
                    </label>
                    <input
                      type="text"
                      value={remoteUrl}
                      onChange={(e) => setRemoteUrl(e.target.value)}
                      placeholder="https://github.com/organization/repo.git"
                      className={`w-full px-3 py-1.5 bg-background border rounded-lg text-xs text-foreground placeholder:text-muted-foreground font-mono focus:outline-none ${
                        fieldErrors.remoteUrl ? 'border-red-500' : 'border-border focus:border-brand-500'
                      }`}
                    />
                    {fieldErrors.remoteUrl && (
                      <p className="mt-1 text-[11px] text-red-600 dark:text-red-400">{fieldErrors.remoteUrl}</p>
                    )}
                  </div>
                  <div>
                    <label className="block text-[11px] font-semibold text-foreground/80 uppercase tracking-wider mb-1">
                      Remote Name
                    </label>
                    <input
                      type="text"
                      value={remoteName}
                      onChange={(e) => setRemoteName(e.target.value)}
                      placeholder="origin"
                      className="w-full px-3 py-1.5 bg-background border border-border rounded-lg text-xs text-foreground font-mono focus:outline-none focus:border-brand-500"
                    />
                  </div>
                </div>

                <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
                  <div>
                    <label className="block text-[11px] font-semibold text-foreground/80 uppercase tracking-wider mb-1">
                      Username <span className="text-muted-foreground font-normal">(optional)</span>
                    </label>
                    <input
                      type="text"
                      value={syncUsername}
                      onChange={(e) => setSyncUsername(e.target.value)}
                      placeholder="e.g., git-user"
                      className="w-full px-3 py-1.5 bg-background border border-border rounded-lg text-xs text-foreground focus:outline-none focus:border-brand-500"
                    />
                  </div>
                  <div>
                    <label className="block text-[11px] font-semibold text-foreground/80 uppercase tracking-wider mb-1">
                      Personal Access Token / Password <span className="text-muted-foreground font-normal">(optional)</span>
                    </label>
                    <input
                      type="password"
                      value={syncToken}
                      onChange={(e) => setSyncToken(e.target.value)}
                      placeholder="ghp_... or token"
                      className="w-full px-3 py-1.5 bg-background border border-border rounded-lg text-xs text-foreground font-mono focus:outline-none focus:border-brand-500"
                    />
                  </div>
                </div>

                <div className="flex items-start gap-2.5 pt-1">
                  <input
                    type="checkbox"
                    id="saveCredentialsCheck"
                    checked={saveCredentials}
                    onChange={(e) => setSaveCredentials(e.target.checked)}
                    disabled={!syncToken.trim()}
                    className="mt-0.5 rounded border-border bg-background text-brand-600 focus:ring-brand-500"
                  />
                  <label htmlFor="saveCredentialsCheck" className="text-[11px] text-muted-foreground cursor-pointer">
                    <span className="font-semibold text-foreground">Save credentials securely for future operations</span>
                    <p className="text-muted-foreground mt-0.5">
                      Encrypted using authenticated AES-256-GCM. Secrets are never logged or stored in plaintext.
                    </p>
                  </label>
                </div>
              </div>
            )}

            {gitOption === 'DEFERRED' && (
              <div className="p-3 bg-surface border border-border rounded-xl">
                <p className="text-[11px] text-muted-foreground">
                  The project structure will be created without Git version control. You can initialize local Git or connect a remote repository at any time later in the workspace.
                </p>
              </div>
            )}
          </div>

          {/* Action buttons */}
          <div className="flex items-center justify-end gap-3 pt-4 border-t border-border">
            <button
              type="button"
              onClick={onClose}
              disabled={isSubmitting}
              className="px-4 py-2 bg-surface-raised hover:bg-surface text-foreground/80 border border-border text-xs font-semibold rounded-xl transition-colors"
            >
              Cancel
            </button>
            <button
              type="submit"
              disabled={isSubmitting}
              className="px-5 py-2 bg-primary-strong hover:bg-primary text-primary-foreground text-xs font-bold rounded-xl transition-colors shadow-sm flex items-center gap-1.5 disabled:opacity-50"
            >
              {isSubmitting ? (
                <span>Creating Project...</span>
              ) : (
                <>
                  <Check className="w-4 h-4" />
                  <span>Create Project</span>
                </>
              )}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
};
