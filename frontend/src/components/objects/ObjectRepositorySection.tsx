import React, { useState, useEffect, useMemo } from 'react';
import {
  Target,
  Plus,
  Search,
  Filter,
  Trash2,
  Edit2,
  Eye,
  RefreshCw,
  AlertCircle,
  Tag,
  Layers,
  Compass,
  Sparkles,
} from 'lucide-react';
import { api } from '../../api/client';
import { fetchHealingProposals } from '../../api/healing';
import { getUserFriendlyError } from '../../utils/errorHandler';
import { TestObjectSummary, TestObject } from '../../types';
import { ObjectModal } from './ObjectModal';
import { ObjectDetailModal } from './ObjectDetailModal';
import { ConfirmModal } from '../common/ConfirmModal';
import { ds, TopCardHighlight } from '../../styles/design-system';

interface ObjectRepositorySectionProps {
  projectId: string;
  onOpenWebSpy?: () => void;
  onOpenHealingForObject?: (objectId: string) => void;
}

export const ObjectRepositorySection: React.FC<ObjectRepositorySectionProps> = ({
  projectId,
  onOpenWebSpy,
  onOpenHealingForObject,
}) => {
  const [objects, setObjects] = useState<TestObjectSummary[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [pendingHealObjectIds, setPendingHealObjectIds] = useState<Set<string>>(new Set());
  const [approvedHealObjectIds, setApprovedHealObjectIds] = useState<Set<string>>(new Set());

  const [searchQuery, setSearchQuery] = useState('');
  const [selectedCategory, setSelectedCategory] = useState<string>('ALL');

  // Modals state
  const [isCreateModalOpen, setIsCreateModalOpen] = useState(false);
  const [editingObject, setEditingObject] = useState<TestObject | null>(null);
  const [viewingObject, setViewingObject] = useState<TestObject | null>(null);
  const [objectToDelete, setObjectToDelete] = useState<TestObjectSummary | null>(null);
  const [isDeleting, setIsDeleting] = useState(false);

  const fetchObjects = async () => {
    setIsLoading(true);
    setErrorMessage(null);
    try {
      const data = await api.listObjects(projectId);
      setObjects(data);
    } catch (err: unknown) {
      setErrorMessage(
        getUserFriendlyError(err, 'Unable to load object repository. Please try again.', 'ObjectRepositorySection.fetchObjects'),
      );
    } finally {
      setIsLoading(false);
    }
  };

  useEffect(() => {
    fetchObjects();
    let cancelled = false;
    Promise.allSettled([
      fetchHealingProposals(projectId, { status: 'PENDING_APPROVAL', size: 100 }),
      fetchHealingProposals(projectId, { status: 'APPROVED', size: 100 }),
    ]).then(([pendingRes, approvedRes]) => {
      if (cancelled) return;
      if (pendingRes.status === 'fulfilled') {
        setPendingHealObjectIds(new Set((pendingRes.value.content || []).map((p) => p.objectId)));
      }
      if (approvedRes.status === 'fulfilled') {
        setApprovedHealObjectIds(new Set((approvedRes.value.content || []).map((p) => p.objectId)));
      }
    });
    return () => {
      cancelled = true;
    };
  }, [projectId]);

  // Derive all unique categories
  const categories = useMemo(() => {
    const set = new Set<string>();
    objects.forEach((obj) => {
      if (obj.category && obj.category.trim()) {
        set.add(obj.category.trim());
      }
    });
    return Array.from(set).sort();
  }, [objects]);

  const filteredObjects = useMemo(() => {
    return objects.filter((obj) => {
      const matchesCategory =
        selectedCategory === 'ALL' ||
        (obj.category && obj.category.toLowerCase() === selectedCategory.toLowerCase());

      if (!matchesCategory) return false;

      if (!searchQuery.trim()) return true;

      const q = searchQuery.toLowerCase();
      return (
        obj.name.toLowerCase().includes(q) ||
        (obj.description && obj.description.toLowerCase().includes(q)) ||
        (obj.primaryValue && obj.primaryValue.toLowerCase().includes(q)) ||
        (obj.category && obj.category.toLowerCase().includes(q))
      );
    });
  }, [objects, searchQuery, selectedCategory]);

  const handleOpenEdit = async (summary: TestObjectSummary | TestObject) => {
    try {
      const full = await api.getObject(projectId, summary.id);
      setEditingObject(full);
    } catch (err: unknown) {
      setErrorMessage(
        getUserFriendlyError(err, 'Unable to load object details for editing.', 'ObjectRepositorySection.openEdit'),
      );
    }
  };

  const handleOpenView = async (summary: TestObjectSummary) => {
    try {
      const full = await api.getObject(projectId, summary.id);
      setViewingObject(full);
    } catch (err: unknown) {
      setErrorMessage(
        getUserFriendlyError(err, 'Unable to load object details.', 'ObjectRepositorySection.openView'),
      );
    }
  };

  const handleConfirmDelete = async () => {
    if (!objectToDelete) return;
    setIsDeleting(true);
    try {
      await api.deleteObject(projectId, objectToDelete.id);
      setObjects((prev) => prev.filter((o) => o.id !== objectToDelete.id));
      setObjectToDelete(null);
    } catch (err: unknown) {
      setErrorMessage(
        getUserFriendlyError(err, 'Unable to delete test object. Please try again.', 'ObjectRepositorySection.deleteObject'),
      );
    } finally {
      setIsDeleting(false);
    }
  };

  const handleObjectSaved = (_saved: TestObject) => {
    fetchObjects();
  };

  return (
    <div className="space-y-5 animate-fadeIn">
      {/* Top Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 pb-4 border-b border-border/70">
        <div>
          <p className={ds.typography.categoryPreHeader}>Element Catalog & Locators</p>
          <h2 className="text-xl md:text-2xl font-bold text-foreground tracking-tight flex items-center gap-2 mt-0.5">
            <div className="p-1.5 rounded-lg bg-primary/10 text-primary border border-primary/25 shrink-0">
              <Target className="w-5 h-5" />
            </div>
            <span>Object Repository</span>
          </h2>
          <p className="mt-0.5 text-xs text-muted-foreground">
            Define, prioritize, and manage web elements and locators for this project.
          </p>
        </div>

        <div className="flex items-center gap-2 self-start sm:self-auto">
          {onOpenWebSpy && (
            <button
              onClick={onOpenWebSpy}
              className={ds.button.secondary}
              title="Launch interactive Web Spy inspection session"
            >
              <Compass className="w-4 h-4 text-cyan" />
              <span>Spy Web</span>
            </button>
          )}

          <button
            onClick={() => setIsCreateModalOpen(true)}
            className={ds.button.primary}
          >
            <Plus className="w-4 h-4" />
            <span>New Object</span>
          </button>
        </div>
      </div>

      {/* Error state banner */}
      {errorMessage && (
        <div className="p-3.5 rounded-xl bg-destructive/10 border border-destructive/20 text-destructive text-xs flex items-start justify-between gap-3">
          <div className="flex items-start gap-2.5">
            <AlertCircle className="w-4 h-4 flex-shrink-0 text-destructive mt-0.5" />
            <div>
              <p className="font-semibold text-foreground">Object Repository Notice</p>
              <p className="text-destructive/90">{errorMessage}</p>
            </div>
          </div>
          <button
            onClick={fetchObjects}
            className="flex items-center gap-1 px-2.5 py-1 bg-destructive/20 hover:bg-destructive/30 text-destructive rounded text-xs font-medium transition-colors"
          >
            <RefreshCw className="w-3 h-3" />
            <span>Retry</span>
          </button>
        </div>
      )}

      {/* Filter and Search Bar */}
      <div className="flex flex-col sm:flex-row items-center justify-between gap-3">
        <div className="flex items-center gap-2 w-full sm:w-auto flex-1">
          <div className="relative flex-1 sm:max-w-xs">
            <Search className="w-4 h-4 absolute left-3 top-1/2 -translate-y-1/2 text-muted-foreground" />
            <input
              type="text"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder="Search by name, locator, description..."
              className={ds.input.search}
            />
          </div>

          {/* Category Dropdown */}
          {categories.length > 0 && (
            <div className="flex items-center gap-1.5 bg-background/80 border border-border/80 rounded-lg px-2.5 py-1 shadow-[inset_0_1px_0_var(--inner-hi)]">
              <Filter className="w-3.5 h-3.5 text-muted-foreground" />
              <select
                value={selectedCategory}
                onChange={(e) => setSelectedCategory(e.target.value)}
                className="bg-transparent text-xs text-foreground focus:outline-none font-medium cursor-pointer"
              >
                <option value="ALL" className="bg-card text-foreground">All Categories ({objects.length})</option>
                {categories.map((c) => (
                  <option key={c} value={c} className="bg-card text-foreground">
                    {c}
                  </option>
                ))}
              </select>
            </div>
          )}
        </div>

        <div className="text-xs text-muted-foreground flex items-center gap-2 self-end sm:self-auto">
          <span className="font-mono">Objects:</span>
          <span className={ds.badge.tech}>
            {filteredObjects.length}
          </span>
        </div>
      </div>

      {/* Loading state */}
      {isLoading && (
        <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
          {[1, 2, 3, 4].map((i) => (
            <div key={i} className="p-5 rounded-2xl border border-border/70 bg-card/40 backdrop-blur-sm animate-pulse space-y-3">
              <div className="h-4 bg-surface-raised rounded w-1/3" />
              <div className="h-3 bg-surface-raised/70 rounded w-2/3" />
              <div className="h-6 bg-surface-raised/50 rounded w-full" />
            </div>
          ))}
        </div>
      )}

      {/* Empty State */}
      {!isLoading && !errorMessage && filteredObjects.length === 0 && (
        <div className="p-10 text-center rounded-2xl border border-border/80 bg-card/50 backdrop-blur-md shadow-sm relative overflow-hidden">
          <TopCardHighlight />
          <div className="w-12 h-12 mx-auto mb-3 rounded-2xl bg-surface border border-border flex items-center justify-center text-muted-foreground">
            <Target className="w-6 h-6 text-primary" />
          </div>
          <h3 className="text-base font-semibold text-foreground">
            {searchQuery || selectedCategory !== 'ALL'
              ? 'No matching test objects'
              : 'Object Repository is empty'}
          </h3>
          <p className="mt-1 text-xs text-muted-foreground max-w-sm mx-auto">
            {searchQuery || selectedCategory !== 'ALL'
              ? 'No objects matched your active search or category filter.'
              : 'Add your first reusable web element locator with fallback strategies for automated self-healing.'}
          </p>
          {!searchQuery && selectedCategory === 'ALL' && (
            <button
              onClick={() => setIsCreateModalOpen(true)}
              className={`mt-4 ${ds.button.primary}`}
            >
              <Plus className="w-3.5 h-3.5" />
              <span>Create Object</span>
            </button>
          )}
        </div>
      )}

      {/* Objects Grid */}
      {!isLoading && filteredObjects.length > 0 && (
        <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
          {filteredObjects.map((obj) => (
            <div
              key={obj.id}
              className="group p-5 rounded-2xl border border-border/80 bg-card/60 hover:bg-card/90 hover:border-input-strong backdrop-blur-md shadow-[0_12px_36px_-16px_var(--shadow-ink)] hover:shadow-[0_20px_50px_-20px_var(--shadow-ink)] transition-all duration-300 flex flex-col justify-between relative overflow-hidden"
            >
              <div aria-hidden="true" className="pointer-events-none absolute inset-x-8 -top-px h-px bg-gradient-to-r from-transparent via-primary/50 to-transparent opacity-0 group-hover:opacity-100 transition-opacity duration-300" />

              <div>
                <div className="flex items-start justify-between gap-3 mb-2.5">
                  <div className="flex items-center gap-2.5">
                    <div className="p-1.5 rounded-lg bg-primary/10 text-primary border border-primary/25 shrink-0">
                      <Target className="w-3.5 h-3.5" />
                    </div>
                    <h4 className="font-semibold text-foreground text-sm group-hover:text-primary transition-colors line-clamp-1">
                      {obj.name}
                    </h4>
                  </div>

                  <div className="flex items-center gap-1.5 flex-shrink-0">
                    {pendingHealObjectIds.has(obj.id) ? (
                      <button
                        type="button"
                        onClick={() => onOpenHealingForObject?.(obj.id)}
                        className="text-[10px] font-mono font-medium px-2 py-0.5 rounded-full bg-amber-500/15 text-amber-700 dark:text-amber-300 border border-amber-500/30 flex items-center gap-1 hover:bg-amber-500/25 transition-colors"
                        title="Pending Self-Healing proposal available"
                      >
                        <Sparkles className="w-2.5 h-2.5" />
                        <span>Pending Heal</span>
                      </button>
                    ) : approvedHealObjectIds.has(obj.id) ? (
                      <button
                        type="button"
                        onClick={() => onOpenHealingForObject?.(obj.id)}
                        className="text-[10px] font-mono font-medium px-2 py-0.5 rounded-full bg-emerald-500/15 text-emerald-700 dark:text-emerald-300 border border-emerald-500/30 flex items-center gap-1 hover:bg-emerald-500/25 transition-colors"
                        title="Recently updated via approved Self-Healing proposal"
                      >
                        <Sparkles className="w-2.5 h-2.5" />
                        <span>Healed</span>
                      </button>
                    ) : null}
                    {obj.category && (
                      <span className="text-[10px] font-mono font-medium px-2 py-0.5 rounded-full bg-surface-raised text-muted-foreground border border-border flex items-center gap-1">
                        <Tag className="w-2.5 h-2.5" />
                        <span>{obj.category}</span>
                      </span>
                    )}
                  </div>
                </div>

                <p className="text-xs text-muted-foreground line-clamp-1 min-h-[18px] mb-3 leading-relaxed">
                  {obj.description || 'No description.'}
                </p>

                {/* Primary Locator Preview */}
                {obj.primaryStrategy && obj.primaryValue && (
                  <div className="p-2.5 rounded-xl bg-background/80 border border-border/70 flex items-center justify-between gap-2 text-xs mb-3 shadow-[inset_0_1px_0_var(--inner-hi)]">
                    <span className={ds.badge.primary}>
                      {obj.primaryStrategy}
                    </span>
                    <code className="text-foreground/90 font-mono text-[11px] truncate flex-1">
                      {obj.primaryValue}
                    </code>
                  </div>
                )}
              </div>

              {/* Card Footer Actions */}
              <div className="flex items-center justify-between pt-3 border-t border-border/60 text-xs">
                <span className="text-[11px] font-mono text-muted-foreground flex items-center gap-1">
                  <Layers className="w-3 h-3 text-muted-foreground/60" />
                  <span>{obj.locatorsCount} {obj.locatorsCount === 1 ? 'locator' : 'locators'}</span>
                </span>

                <div className="flex items-center gap-1">
                  <button
                    onClick={() => handleOpenView(obj)}
                    className="p-1.5 rounded-lg text-muted-foreground hover:text-foreground hover:bg-surface-raised border border-transparent hover:border-border/60 transition-colors"
                    title="View details & locators"
                    aria-label={`View ${obj.name}`}
                  >
                    <Eye className="w-3.5 h-3.5" />
                  </button>
                  <button
                    onClick={() => handleOpenEdit(obj)}
                    className="p-1.5 rounded-lg text-muted-foreground hover:text-primary hover:bg-surface-raised border border-transparent hover:border-border/60 transition-colors"
                    title="Edit object"
                    aria-label={`Edit ${obj.name}`}
                  >
                    <Edit2 className="w-3.5 h-3.5" />
                  </button>
                  <button
                    onClick={() => setObjectToDelete(obj)}
                    className="p-1.5 rounded-lg text-muted-foreground hover:text-destructive hover:bg-destructive/10 border border-transparent hover:border-destructive/20 transition-colors"
                    title="Delete object"
                    aria-label={`Delete ${obj.name}`}
                  >
                    <Trash2 className="w-3.5 h-3.5" />
                  </button>
                </div>
              </div>
            </div>
          ))}
        </div>
      )}

      {/* Create / Edit Modal */}
      {(isCreateModalOpen || editingObject) && (
        <ObjectModal
          isOpen={isCreateModalOpen || !!editingObject}
          projectId={projectId}
          initialObject={editingObject}
          onClose={() => {
            setIsCreateModalOpen(false);
            setEditingObject(null);
          }}
          onSaved={handleObjectSaved}
        />
      )}

      {/* Detail Modal */}
      {viewingObject && (
        <ObjectDetailModal
          isOpen={!!viewingObject}
          object={viewingObject}
          onClose={() => setViewingObject(null)}
          onEdit={(obj) => {
            setViewingObject(null);
            setEditingObject(obj);
          }}
          onDelete={(obj) => {
            setViewingObject(null);
            setObjectToDelete({
              id: obj.id,
              name: obj.name,
              description: obj.description,
              category: obj.category,
              locatorsCount: obj.locators.length,
              primaryStrategy: obj.locators.length > 0 ? obj.locators[0].strategy : null,
              primaryValue: obj.locators.length > 0 ? obj.locators[0].value : null,
              createdAt: obj.createdAt,
              updatedAt: obj.updatedAt,
            });
          }}
        />
      )}

      {/* Delete Confirmation Modal */}
      <ConfirmModal
        isOpen={!!objectToDelete}
        title="Delete Test Object"
        message={`Are you sure you want to delete "${objectToDelete?.name}" from the Object Repository?`}
        warningNote="This will permanently delete this element definition and its YAML file from the objects/ directory."
        confirmLabel="Delete Object"
        cancelLabel="Keep Object"
        isDanger={true}
        isLoading={isDeleting}
        onConfirm={handleConfirmDelete}
        onCancel={() => setObjectToDelete(null)}
      />
    </div>
  );
};
