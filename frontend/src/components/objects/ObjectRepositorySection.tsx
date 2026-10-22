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
} from 'lucide-react';
import { api, ApiClientError } from '../../api/client';
import { TestObjectSummary, TestObject } from '../../types';
import { ObjectModal } from './ObjectModal';
import { ObjectDetailModal } from './ObjectDetailModal';
import { ConfirmModal } from '../common/ConfirmModal';

interface ObjectRepositorySectionProps {
  projectId: string;
  onOpenWebSpy?: () => void;
}

export const ObjectRepositorySection: React.FC<ObjectRepositorySectionProps> = ({ projectId, onOpenWebSpy }) => {
  const [objects, setObjects] = useState<TestObjectSummary[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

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
      if (err instanceof ApiClientError) {
        setErrorMessage(err.message);
      } else if (err instanceof Error) {
        setErrorMessage(err.message);
      } else {
        setErrorMessage('Failed to load object repository');
      }
    } finally {
      setIsLoading(false);
    }
  };

  useEffect(() => {
    fetchObjects();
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
      const msg = err instanceof Error ? err.message : 'Failed to fetch object for editing';
      setErrorMessage(msg);
    }
  };

  const handleOpenView = async (summary: TestObjectSummary) => {
    try {
      const full = await api.getObject(projectId, summary.id);
      setViewingObject(full);
    } catch (err: unknown) {
      const msg = err instanceof Error ? err.message : 'Failed to fetch object details';
      setErrorMessage(msg);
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
      const msg = err instanceof Error ? err.message : 'Failed to delete test object';
      setErrorMessage(msg);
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
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 pb-4 border-b border-slate-700/80">
        <div>
          <h2 className="text-xl font-bold text-white tracking-tight flex items-center gap-2">
            <Target className="w-5 h-5 text-brand-400" />
            <span>Object Repository</span>
          </h2>
          <p className="mt-0.5 text-xs text-slate-400">
            Define, prioritize, and manage web elements and locators for this project.
          </p>
        </div>

        <div className="flex items-center gap-2 self-start sm:self-auto">
          {onOpenWebSpy && (
            <button
              onClick={onOpenWebSpy}
              className="inline-flex items-center gap-1.5 px-3.5 py-2 bg-teal-500/10 hover:bg-teal-500/20 text-teal-300 border border-teal-500/30 rounded-lg font-semibold text-xs transition-colors shadow-sm"
              title="Launch interactive Web Spy inspection session"
            >
              <Compass className="w-4 h-4 text-teal-400" />
              <span>Spy Web</span>
            </button>
          )}

          <button
            onClick={() => setIsCreateModalOpen(true)}
            className="inline-flex items-center gap-2 px-3.5 py-2 bg-brand-600 hover:bg-brand-500 text-white rounded-lg font-semibold text-xs transition-colors shadow-sm"
          >
            <Plus className="w-4 h-4" />
            <span>New Object</span>
          </button>
        </div>
      </div>

      {/* Error state banner */}
      {errorMessage && (
        <div className="p-3.5 rounded-xl bg-red-500/10 border border-red-500/20 text-red-300 text-xs flex items-start justify-between gap-3">
          <div className="flex items-start gap-2.5">
            <AlertCircle className="w-4 h-4 flex-shrink-0 text-red-400 mt-0.5" />
            <div>
              <p className="font-semibold text-white">Object Repository Notice</p>
              <p className="text-red-300/90">{errorMessage}</p>
            </div>
          </div>
          <button
            onClick={fetchObjects}
            className="flex items-center gap-1 px-2.5 py-1 bg-red-500/20 hover:bg-red-500/30 text-red-200 rounded text-xs font-medium transition-colors"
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
            <Search className="w-4 h-4 absolute left-3 top-1/2 -translate-y-1/2 text-slate-500" />
            <input
              type="text"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder="Search by name, locator, description..."
              className="w-full pl-9 pr-3.5 py-1.5 bg-slate-900 border border-slate-700/80 rounded-lg text-xs text-slate-200 placeholder-slate-500 focus:outline-none focus:border-brand-500 transition-colors"
            />
          </div>

          {/* Category Dropdown */}
          {categories.length > 0 && (
            <div className="flex items-center gap-1.5 bg-slate-900 border border-slate-700/80 rounded-lg px-2.5 py-1">
              <Filter className="w-3.5 h-3.5 text-slate-400" />
              <select
                value={selectedCategory}
                onChange={(e) => setSelectedCategory(e.target.value)}
                className="bg-transparent text-xs text-slate-200 focus:outline-none font-medium cursor-pointer"
              >
                <option value="ALL" className="bg-slate-900 text-white">All Categories ({objects.length})</option>
                {categories.map((c) => (
                  <option key={c} value={c} className="bg-slate-900 text-white">
                    {c}
                  </option>
                ))}
              </select>
            </div>
          )}
        </div>

        <div className="text-xs text-slate-400 flex items-center gap-2 self-end sm:self-auto">
          <span>Objects:</span>
          <span className="px-2 py-0.5 rounded-full bg-slate-800 text-slate-300 font-semibold border border-slate-700">
            {filteredObjects.length}
          </span>
        </div>
      </div>

      {/* Loading state */}
      {isLoading && (
        <div className="grid grid-cols-1 md:grid-cols-2 gap-3.5">
          {[1, 2, 3, 4].map((i) => (
            <div key={i} className="p-4 rounded-xl bg-slate-800/40 border border-slate-700/50 animate-pulse space-y-3">
              <div className="h-4 bg-slate-700/60 rounded w-1/3" />
              <div className="h-3 bg-slate-700/40 rounded w-2/3" />
              <div className="h-6 bg-slate-700/30 rounded w-full" />
            </div>
          ))}
        </div>
      )}

      {/* Empty State */}
      {!isLoading && !errorMessage && filteredObjects.length === 0 && (
        <div className="p-10 text-center rounded-2xl bg-slate-900/60 border border-slate-800">
          <div className="w-12 h-12 mx-auto mb-3 rounded-2xl bg-slate-800 border border-slate-700 flex items-center justify-center text-slate-400">
            <Target className="w-6 h-6 text-brand-400" />
          </div>
          <h3 className="text-base font-semibold text-white">
            {searchQuery || selectedCategory !== 'ALL'
              ? 'No matching test objects'
              : 'Object Repository is empty'}
          </h3>
          <p className="mt-1 text-xs text-slate-400 max-w-sm mx-auto">
            {searchQuery || selectedCategory !== 'ALL'
              ? 'No objects matched your active search or category filter.'
              : 'Add your first reusable web element locator with fallback strategies for automated self-healing.'}
          </p>
          {!searchQuery && selectedCategory === 'ALL' && (
            <button
              onClick={() => setIsCreateModalOpen(true)}
              className="mt-4 inline-flex items-center gap-1.5 px-3.5 py-2 bg-brand-600 hover:bg-brand-500 text-white rounded-lg font-semibold text-xs transition-colors shadow-sm"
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
              className="group p-4 rounded-xl bg-slate-800/80 border border-slate-700/80 hover:border-brand-500/50 hover:bg-slate-800 transition-all duration-200 flex flex-col justify-between shadow-sm"
            >
              <div>
                <div className="flex items-start justify-between gap-3 mb-2">
                  <div className="flex items-center gap-2">
                    <div className="p-1.5 rounded-lg bg-brand-500/10 text-brand-400 border border-brand-500/20">
                      <Target className="w-3.5 h-3.5" />
                    </div>
                    <h4 className="font-semibold text-white text-sm group-hover:text-brand-300 transition-colors line-clamp-1">
                      {obj.name}
                    </h4>
                  </div>

                  {obj.category && (
                    <span className="text-[10px] font-medium px-2 py-0.5 rounded-full bg-slate-700/80 text-slate-300 border border-slate-600/70 flex items-center gap-1 flex-shrink-0">
                      <Tag className="w-2.5 h-2.5" />
                      <span>{obj.category}</span>
                    </span>
                  )}
                </div>

                <p className="text-xs text-slate-400 line-clamp-1 min-h-[18px] mb-3">
                  {obj.description || 'No description.'}
                </p>

                {/* Primary Locator Preview */}
                {obj.primaryStrategy && obj.primaryValue && (
                  <div className="p-2 rounded-lg bg-slate-950/80 border border-slate-800/80 flex items-center justify-between gap-2 text-xs mb-3">
                    <span className="text-[10px] uppercase font-bold font-mono px-1.5 py-0.5 rounded bg-brand-500/10 text-brand-300 border border-brand-500/20 flex-shrink-0">
                      {obj.primaryStrategy}
                    </span>
                    <code className="text-slate-300 font-mono text-[11px] truncate flex-1">
                      {obj.primaryValue}
                    </code>
                  </div>
                )}
              </div>

              {/* Card Footer Actions */}
              <div className="flex items-center justify-between pt-3 border-t border-slate-700/60 text-xs">
                <span className="text-[11px] text-slate-400 flex items-center gap-1">
                  <Layers className="w-3 h-3 text-slate-500" />
                  <span>{obj.locatorsCount} {obj.locatorsCount === 1 ? 'locator' : 'locators'}</span>
                </span>

                <div className="flex items-center gap-1">
                  <button
                    onClick={() => handleOpenView(obj)}
                    className="p-1.5 rounded-lg text-slate-400 hover:text-white hover:bg-slate-700/60 transition-colors"
                    title="View details & locators"
                    aria-label={`View ${obj.name}`}
                  >
                    <Eye className="w-3.5 h-3.5" />
                  </button>
                  <button
                    onClick={() => handleOpenEdit(obj)}
                    className="p-1.5 rounded-lg text-slate-400 hover:text-brand-300 hover:bg-slate-700/60 transition-colors"
                    title="Edit object"
                    aria-label={`Edit ${obj.name}`}
                  >
                    <Edit2 className="w-3.5 h-3.5" />
                  </button>
                  <button
                    onClick={() => setObjectToDelete(obj)}
                    className="p-1.5 rounded-lg text-slate-400 hover:text-red-400 hover:bg-red-500/10 transition-colors"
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
