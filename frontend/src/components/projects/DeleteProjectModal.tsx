import React, { useState, useEffect } from 'react';
import {
  X,
  AlertTriangle,
  HardDrive,
  Trash2,
  FolderMinus,
  UploadCloud,
  CheckCircle2,
  Info,
  RefreshCw,
} from 'lucide-react';
import { api } from '../../api/client';
import { getUserFriendlyError } from '../../utils/errorHandler';
import { ProjectSummary, ProjectDeletionCheckResponse, DeleteProjectPayload } from '../../types';

interface DeleteProjectModalProps {
  isOpen: boolean;
  project: ProjectSummary | null;
  onClose: () => void;
  onDeleted: (projectId: string) => void;
}

export const DeleteProjectModal: React.FC<DeleteProjectModalProps> = ({
  isOpen,
  project,
  onClose,
  onDeleted,
}) => {
  const [selectedOption, setSelectedOption] = useState<'UNREGISTER' | 'DELETE_DISK'>('UNREGISTER');
  const [isLoadingCheck, setIsLoadingCheck] = useState(false);
  const [deletionCheck, setDeletionCheck] = useState<ProjectDeletionCheckResponse | null>(null);
  const [isDeleting, setIsDeleting] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  // User confirmations
  const [confirmUncommitted, setConfirmUncommitted] = useState(false);
  const [confirmUnpushed, setConfirmUnpushed] = useState(false);

  useEffect(() => {
    if (isOpen && project) {
      setSelectedOption('UNREGISTER');
      setDeletionCheck(null);
      setErrorMessage(null);
      setConfirmUncommitted(false);
      setConfirmUnpushed(false);
      setIsDeleting(false);

      // Pre-fetch deletion check in background
      setIsLoadingCheck(true);
      api.checkProjectDeletion(project.id)
        .then((res) => {
          setDeletionCheck(res);
        })
        .catch((err: unknown) => {
          console.warn('Failed to check deletion status:', err);
        })
        .finally(() => {
          setIsLoadingCheck(false);
        });
    }
  }, [isOpen, project]);

  if (!isOpen || !project) return null;

  const handleOptionA_RemoveFromOpenAutomate = async () => {
    setIsDeleting(true);
    setErrorMessage(null);
    try {
      await api.deleteProject(project.id, { deleteFromDisk: false });
      onDeleted(project.id);
      onClose();
    } catch (err: unknown) {
      const msg = getUserFriendlyError(
        err,
        'Unable to remove the project from OpenAutomate. Please try again.',
        'DeleteProjectModal.removeFromWorkspace',
      );
      setErrorMessage(msg);
      setIsDeleting(false);
    }
  };

  const executeDiskDeletion = async (payload: DeleteProjectPayload) => {
    setIsDeleting(true);
    setErrorMessage(null);
    try {
      await api.deleteProject(project.id, {
        ...payload,
        deleteFromDisk: true,
      });
      onDeleted(project.id);
      onClose();
    } catch (err: unknown) {
      const msg = getUserFriendlyError(
        err,
        'Unable to delete the project from disk. Please try again.',
        'DeleteProjectModal.deleteFromDisk',
      );
      setErrorMessage(msg);
      setIsDeleting(false);
    }
  };

  const isGit = deletionCheck?.gitRepo ?? false;
  const hasUncommitted = deletionCheck?.hasUncommittedChanges ?? false;
  const hasUnpushed = deletionCheck?.hasUnpushedCommits ?? false;
  const isUnverifiablePush = Boolean(
    deletionCheck &&
    isGit &&
    ['NO_UPSTREAM', 'NO_REMOTE', 'UNREACHABLE_REMOTE', 'DIVERGED'].includes(deletionCheck.pushStatus)
  );
  const canPush = deletionCheck?.canPush ?? false;

  const handlePushAndDelete = async () => {
    if (hasUncommitted && !confirmUncommitted) {
      setErrorMessage('Please acknowledge that uncommitted changes will not be pushed and will be permanently lost.');
      return;
    }
    await executeDiskDeletion({
      pushBeforeDelete: true,
      confirmDeleteUncommitted: confirmUncommitted,
    });
  };

  const handleDeleteWithoutPushing = async () => {
    if (hasUncommitted && !confirmUncommitted) {
      setErrorMessage('Please acknowledge that uncommitted changes will be permanently lost.');
      return;
    }
    if ((hasUnpushed || isUnverifiablePush) && !confirmUnpushed) {
      setErrorMessage('Please acknowledge that unpushed commits will be permanently lost.');
      return;
    }
    await executeDiskDeletion({
      pushBeforeDelete: false,
      confirmDeleteUncommitted: confirmUncommitted,
      confirmDeleteUnpushed: confirmUnpushed,
    });
  };

  const handleCleanDiskDelete = async () => {
    if (hasUncommitted && !confirmUncommitted) {
      setErrorMessage('Please acknowledge that uncommitted changes will be permanently lost.');
      return;
    }
    await executeDiskDeletion({
      pushBeforeDelete: false,
      confirmDeleteUncommitted: confirmUncommitted,
      confirmDeleteUnpushed: true,
    });
  };

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-labelledby="delete-project-title"
      className="fixed inset-0 !mt-0 z-[60] flex items-center justify-center p-4 bg-black/70 backdrop-blur-sm animate-fadeIn"
    >
      <div className="relative w-full max-w-2xl bg-card border border-border rounded-2xl shadow-2xl overflow-hidden flex flex-col max-h-[90vh] text-card-foreground oa-modal-enter">
        {/* Header */}
        <div className="flex items-center justify-between px-6 py-4 border-b border-border bg-surface/60">
          <div className="flex items-center gap-2.5">
            <div className="p-2 rounded-xl bg-red-500/10 text-red-600 dark:text-red-400 border border-red-500/20">
              <Trash2 className="w-5 h-5" />
            </div>
            <div>
              <h2 id="delete-project-title" className="text-base font-bold text-foreground tracking-tight">
                Delete Project: {project.name}
              </h2>
              <p className="text-xs text-muted-foreground font-mono truncate max-w-md">{project.path}</p>
            </div>
          </div>
          <button
            onClick={onClose}
            disabled={isDeleting}
            className="p-1.5 rounded-lg text-muted-foreground hover:text-foreground hover:bg-surface-raised transition-colors"
          >
            <X className="w-5 h-5" />
          </button>
        </div>

        {/* Error message */}
        {errorMessage && (
          <div className="mx-6 mt-4 p-3.5 bg-red-500/10 border border-red-500/25 rounded-xl text-red-700 dark:text-red-300 text-xs flex items-start gap-2.5 animate-fadeIn">
            <AlertTriangle className="w-4 h-4 text-red-600 dark:text-red-400 flex-shrink-0 mt-0.5" />
            <span>{errorMessage}</span>
          </div>
        )}

        <div className="p-6 space-y-6 overflow-y-auto">
          {/* Step 1: Select between Option A and Option B */}
          <div className="space-y-3">
            <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider">
              Choose Deletion Action
            </label>
            <div className="grid grid-cols-1 md:grid-cols-2 gap-3.5">
              {/* Option A Card */}
              <div
                onClick={() => setSelectedOption('UNREGISTER')}
                className={`p-4 rounded-xl border-2 cursor-pointer transition-all ${
                  selectedOption === 'UNREGISTER'
                    ? 'border-brand-500 bg-brand-500/10 ring-1 ring-brand-500/40'
                    : 'border-border bg-surface hover:border-border/80 hover:bg-surface-raised/60'
                }`}
              >
                <div className="flex items-center gap-2.5 mb-2">
                  <FolderMinus
                    className={`w-5 h-5 ${
                      selectedOption === 'UNREGISTER' ? 'text-brand-600 dark:text-brand-400' : 'text-muted-foreground'
                    }`}
                  />
                  <span className="text-sm font-bold text-foreground">Remove from OpenAutomate</span>
                </div>
                <p className="text-xs text-muted-foreground leading-relaxed">
                  Remove this project from OpenAutomate. Its files and local Git repository will remain on disk, so you
                  can open or register the project again later.
                </p>
                <div className="mt-2.5 inline-flex items-center gap-1.5 text-[11px] text-brand-700 dark:text-brand-300/90 font-medium">
                  <CheckCircle2 className="w-3.5 h-3.5 text-brand-600 dark:text-brand-400" />
                  <span>Safest: Files preserved on disk</span>
                </div>
              </div>

              {/* Option B Card */}
              <div
                onClick={() => setSelectedOption('DELETE_DISK')}
                className={`p-4 rounded-xl border-2 cursor-pointer transition-all ${
                  selectedOption === 'DELETE_DISK'
                    ? 'border-red-500 bg-red-500/10 ring-1 ring-red-500/40'
                    : 'border-border bg-surface hover:border-border/80 hover:bg-surface-raised/60'
                }`}
              >
                <div className="flex items-center gap-2.5 mb-2">
                  <HardDrive
                    className={`w-5 h-5 ${
                      selectedOption === 'DELETE_DISK' ? 'text-red-600 dark:text-red-400' : 'text-muted-foreground'
                    }`}
                  />
                  <span className="text-sm font-bold text-foreground">Delete Project from Disk</span>
                </div>
                <p className="text-xs text-muted-foreground leading-relaxed">
                  Permanently delete this project's directory, including its local Git repository, project files,
                  uncommitted changes, and locally stored execution artifacts.
                </p>
                <div className="mt-2.5 inline-flex items-center gap-1.5 text-[11px] text-red-700 dark:text-red-300/90 font-medium">
                  <AlertTriangle className="w-3.5 h-3.5 text-red-600 dark:text-red-400" />
                  <span>Irreversible: Deletes local directory</span>
                </div>
              </div>
            </div>
          </div>

          {/* Details for Option A */}
          {selectedOption === 'UNREGISTER' && (
            <div className="p-4 bg-surface border border-border rounded-xl space-y-2 text-xs text-foreground/80">
              <div className="flex items-center gap-2 text-brand-700 dark:text-brand-300 font-semibold">
                <Info className="w-4 h-4" />
                <span>Registry Unregistration</span>
              </div>
              <p className="leading-relaxed text-muted-foreground">
                Removing this project unregisters it from the application registry. Execution history and artifact
                metadata stored in the application database will be cleaned up, but no files, commits, branches, or
                working tree changes on disk will be touched.
              </p>
            </div>
          )}

          {/* Details & Git Inspection for Option B */}
          {selectedOption === 'DELETE_DISK' && (
            <div className="space-y-4">
              {isLoadingCheck && (
                <div className="p-4 bg-surface border border-border rounded-xl flex items-center justify-center gap-2.5 text-xs text-foreground/80">
                  <RefreshCw className="w-4 h-4 animate-spin text-brand-600 dark:text-brand-400" />
                  <span>Inspecting project Git repository and working tree status...</span>
                </div>
              )}

              {deletionCheck && (
                <div className="space-y-3.5">
                  {/* Non-Git warning */}
                  {!isGit && (
                    <div className="p-3.5 bg-surface border border-border rounded-xl text-xs text-foreground/80">
                      <p className="font-semibold text-foreground">Non-Git Project</p>
                      <p className="text-muted-foreground mt-1">
                        This project directory is not a Git repository. Deleting it will permanently remove all files on
                        disk.
                      </p>
                    </div>
                  )}

                  {/* Uncommitted changes check */}
                  {hasUncommitted && (
                    <div className="p-3.5 bg-amber-500/10 border border-amber-500/25 rounded-xl space-y-2 text-xs text-amber-800 dark:text-amber-200">
                      <div className="flex items-center gap-2 font-bold text-amber-700 dark:text-amber-300">
                        <AlertTriangle className="w-4 h-4 text-amber-600 dark:text-amber-400" />
                        <span>Uncommitted Changes Detected</span>
                      </div>
                      <p className="text-amber-800/90 dark:text-amber-200/90 leading-relaxed">
                        This project has uncommitted changes that will be permanently lost when the directory is
                        deleted. Note that OpenAutomate normally auto-commits definition changes, but not all filesystem
                        changes or ignored runtime artifacts are committed. Pushing existing commits will NOT preserve
                        these uncommitted changes.
                      </p>
                      {deletionCheck.uncommittedFiles && deletionCheck.uncommittedFiles.length > 0 && (
                        <div className="p-2 bg-background/70 rounded-lg font-mono text-[11px] text-amber-700 dark:text-amber-300 max-h-24 overflow-y-auto">
                          {deletionCheck.uncommittedFiles.slice(0, 10).map((file: string, i: number) => (
                            <div key={i} className="truncate">
                              • {file}
                            </div>
                          ))}
                          {deletionCheck.uncommittedFiles.length > 10 && (
                            <div className="text-muted-foreground mt-1">
                              + {deletionCheck.uncommittedFiles.length - 10} more files...
                            </div>
                          )}
                        </div>
                      )}
                      <label className="flex items-center gap-2 pt-1 cursor-pointer select-none">
                        <input
                          type="checkbox"
                          checked={confirmUncommitted}
                          onChange={(e) => setConfirmUncommitted(e.target.checked)}
                          className="rounded border-amber-500/40 text-amber-600 focus:ring-amber-500/40 bg-background"
                        />
                        <span className="font-semibold text-amber-800 dark:text-amber-300 text-[11px]">
                          I understand that uncommitted changes will be permanently lost.
                        </span>
                      </label>
                    </div>
                  )}

                  {/* Unpushed commits check */}
                  {hasUnpushed && (
                    <div className="p-3.5 bg-red-500/10 border border-red-500/25 rounded-xl space-y-2.5 text-xs text-red-800 dark:text-red-200">
                      <div className="flex items-center gap-2 font-bold text-red-700 dark:text-red-300">
                        <UploadCloud className="w-4 h-4 text-red-600 dark:text-red-400" />
                        <span>
                          {deletionCheck.unpushedCommitCount} Local Commit(s) Ahead of Remote Tracking Branch
                        </span>
                      </div>
                      <p className="text-red-800/90 dark:text-red-200/90 leading-relaxed">
                        This project has local commits that have not been pushed to its remote repository. Deleting the
                        project will remove the local Git history and these commits from this workspace.
                      </p>
                      {deletionCheck.unpushedCommitSummary && deletionCheck.unpushedCommitSummary.length > 0 && (
                        <div className="p-2 bg-background/70 rounded-lg font-mono text-[11px] text-red-700 dark:text-red-300 max-h-24 overflow-y-auto">
                          {deletionCheck.unpushedCommitSummary.map((sum: string, i: number) => (
                            <div key={i} className="truncate">
                              • {sum}
                            </div>
                          ))}
                        </div>
                      )}
                      <label className="flex items-center gap-2 pt-1 cursor-pointer select-none">
                        <input
                          type="checkbox"
                          checked={confirmUnpushed}
                          onChange={(e) => setConfirmUnpushed(e.target.checked)}
                          className="rounded border-red-500/40 text-red-600 focus:ring-red-500/40 bg-background"
                        />
                        <span className="font-semibold text-red-800 dark:text-red-300 text-[11px]">
                          I understand that unpushed local commits will be permanently lost if deleting without pushing.
                        </span>
                      </label>
                    </div>
                  )}

                  {/* Unverifiable push status check */}
                  {isUnverifiablePush && !hasUnpushed && (
                    <div className="p-3.5 bg-amber-500/10 border border-amber-500/25 rounded-xl space-y-2 text-xs text-amber-800 dark:text-amber-200">
                      <div className="flex items-center gap-2 font-bold text-amber-700 dark:text-amber-300">
                        <AlertTriangle className="w-4 h-4 text-amber-600 dark:text-amber-400" />
                        <span>Push Status Cannot Be Verified ({deletionCheck.pushStatus})</span>
                      </div>
                      <p className="text-amber-800/90 dark:text-amber-200/90 leading-relaxed">
                        OpenAutomate cannot reliably verify whether all local commits have been pushed because no
                        upstream tracking branch is configured or the remote repository is not accessible.
                      </p>
                      <label className="flex items-center gap-2 pt-1 cursor-pointer select-none">
                        <input
                          type="checkbox"
                          checked={confirmUnpushed}
                          onChange={(e) => setConfirmUnpushed(e.target.checked)}
                          className="rounded border-amber-500/40 text-amber-600 focus:ring-amber-500/40 bg-background"
                        />
                        <span className="font-semibold text-amber-800 dark:text-amber-300 text-[11px]">
                          I understand that unpushed commits may be lost from this workspace.
                        </span>
                      </label>
                    </div>
                  )}

                  {/* Fully pushed and clean */}
                  {isGit &&
                    !hasUncommitted &&
                    !hasUnpushed &&
                    deletionCheck.pushStatus === 'PUSHED' && (
                      <div className="p-3.5 bg-emerald-500/10 border border-emerald-500/25 rounded-xl text-xs text-emerald-700 dark:text-emerald-300 flex items-center gap-2.5">
                        <CheckCircle2 className="w-4 h-4 text-emerald-600 dark:text-emerald-400 flex-shrink-0" />
                        <span>
                          Repository is synchronized: all commits have been pushed to {deletionCheck.upstreamBranch || 'remote'} and working tree is clean.
                        </span>
                      </div>
                    )}
                </div>
              )}
            </div>
          )}
        </div>

        {/* Footer Actions */}
        <div className="flex flex-col sm:flex-row items-center justify-between gap-3 px-6 py-4 border-t border-border bg-surface/80">
          <button
            type="button"
            onClick={onClose}
            disabled={isDeleting}
            className="w-full sm:w-auto px-4 py-2 bg-surface-raised hover:bg-surface text-foreground/80 border border-border text-xs font-semibold rounded-xl transition-colors order-2 sm:order-1"
          >
            Cancel
          </button>

          <div className="flex flex-wrap items-center gap-2.5 w-full sm:w-auto justify-end order-1 sm:order-2">
            {/* Option A Action */}
            {selectedOption === 'UNREGISTER' && (
              <button
                type="button"
                onClick={handleOptionA_RemoveFromOpenAutomate}
                disabled={isDeleting}
                className="w-full sm:w-auto px-5 py-2.5 bg-brand-600 hover:bg-brand-500 text-white text-xs font-bold rounded-xl transition-colors shadow-sm flex items-center justify-center gap-2 disabled:opacity-50"
              >
                {isDeleting ? (
                  <span>Removing...</span>
                ) : (
                  <>
                    <FolderMinus className="w-4 h-4" />
                    <span>Remove from OpenAutomate</span>
                  </>
                )}
              </button>
            )}

            {/* Option B Actions */}
            {selectedOption === 'DELETE_DISK' && (
              <>
                {/* If unpushed commits exist and can push: offer Choice 1: Push Changes and Delete */}
                {hasUnpushed && canPush && (
                  <button
                    type="button"
                    onClick={handlePushAndDelete}
                    disabled={isDeleting || (hasUncommitted && !confirmUncommitted)}
                    className="w-full sm:w-auto px-4 py-2.5 bg-purple-600 hover:bg-purple-500 text-white text-xs font-bold rounded-xl transition-colors shadow-sm flex items-center justify-center gap-2 disabled:opacity-50"
                  >
                    {isDeleting ? (
                      <span>Pushing &amp; Deleting...</span>
                    ) : (
                      <>
                        <UploadCloud className="w-4 h-4" />
                        <span>Push Changes &amp; Delete</span>
                      </>
                    )}
                  </button>
                )}

                {/* Choice 2: Delete Without Pushing (or normal disk delete if clean or non-Git) */}
                {hasUnpushed || isUnverifiablePush ? (
                  <button
                    type="button"
                    onClick={handleDeleteWithoutPushing}
                    disabled={
                      isDeleting ||
                      !confirmUnpushed ||
                      (hasUncommitted && !confirmUncommitted)
                    }
                    className="w-full sm:w-auto px-4 py-2.5 bg-red-600 hover:bg-red-500 text-white text-xs font-bold rounded-xl transition-colors shadow-sm flex items-center justify-center gap-2 disabled:opacity-50"
                  >
                    {isDeleting ? (
                      <span>Deleting...</span>
                    ) : (
                      <>
                        <Trash2 className="w-4 h-4" />
                        <span>Delete Without Pushing</span>
                      </>
                    )}
                  </button>
                ) : (
                  <button
                    type="button"
                    onClick={handleCleanDiskDelete}
                    disabled={
                      isDeleting ||
                      (hasUncommitted && !confirmUncommitted)
                    }
                    className="w-full sm:w-auto px-5 py-2.5 bg-red-600 hover:bg-red-500 text-white text-xs font-bold rounded-xl transition-colors shadow-sm flex items-center justify-center gap-2 disabled:opacity-50"
                  >
                    {isDeleting ? (
                      <span>Deleting from Disk...</span>
                    ) : (
                      <>
                        <Trash2 className="w-4 h-4" />
                        <span>Delete Project from Disk</span>
                      </>
                    )}
                  </button>
                )}
              </>
            )}
          </div>
        </div>
      </div>
    </div>
  );
};
