import React, { useState } from 'react';
import {
  Folder,
  Layers,
  Search,
  Check,
  FileText,
  Server,
  Key,
  FolderKanban,
  FileCode,
  Play,
  Video,
  Eye,
  Database,
  Clock,
  Lock,
  GitBranch,
  Wrench,
  PanelLeftClose,
  PanelLeftOpen,
} from 'lucide-react';
import { LogSource } from '../../../types/logs';

interface LogSourceSidebarProps {
  sources: LogSource[];
  selectedSource: string;
  onSelectSource: (sourceId: string) => void;
}

const SOURCE_ICON_MAP: Record<string, React.FC<{ className?: string }>> = {
  application: Server,
  api: FileCode,
  auth: Key,
  'project-management': FolderKanban,
  'object-repository': Folder,
  'test-authoring': FileText,
  execution: Play,
  'trace-viewer': Video,
  'web-spy': Eye,
  'web-recorder': Video,
  'test-suites': Layers,
  'data-manager': Database,
  scheduler: Clock,
  concurrency: Lock,
  'git-integration': GitBranch,
  'admin-maintenance': Wrench,
};

export const LogSourceSidebar: React.FC<LogSourceSidebarProps> = ({
  sources,
  selectedSource,
  onSelectSource,
}) => {
  const [query, setQuery] = useState('');
  const [isCollapsed, setIsCollapsed] = useState(false);

  const filteredSources = sources.filter(
    (s) =>
      s.name.toLowerCase().includes(query.toLowerCase()) ||
      s.filename.toLowerCase().includes(query.toLowerCase()) ||
      s.id.toLowerCase().includes(query.toLowerCase())
  );

  const formatFileSize = (bytes: number) => {
    if (bytes === 0) return '0 B';
    const k = 1024;
    const sizes = ['B', 'KB', 'MB', 'GB'];
    const i = Math.floor(Math.log(bytes) / Math.log(k));
    return parseFloat((bytes / Math.pow(k, i)).toFixed(1)) + ' ' + sizes[i];
  };

  return (
    <aside
      className={`border-r border-border bg-card/85 flex flex-col shrink-0 transition-all duration-200 select-none ${
        isCollapsed ? 'w-14' : 'w-64 lg:w-72'
      }`}
    >
      {/* Sidebar Header & Toggle */}
      <div className="p-3 border-b border-border flex items-center justify-between">
        {!isCollapsed && (
          <div className="text-xs font-semibold text-muted-foreground uppercase tracking-wider flex items-center justify-between flex-1 mr-2">
            <span>Log Categories</span>
            <span className="text-[10px] text-muted-foreground font-mono">16 Sources</span>
          </div>
        )}
        <button
          type="button"
          onClick={() => setIsCollapsed(!isCollapsed)}
          className="p-1 rounded-lg text-muted-foreground hover:text-foreground hover:bg-surface-raised transition-colors mx-auto"
          title={isCollapsed ? 'Expand category sidebar' : 'Collapse category sidebar'}
          aria-label={isCollapsed ? 'Expand category sidebar' : 'Collapse category sidebar'}
        >
          {isCollapsed ? <PanelLeftOpen className="w-4 h-4" /> : <PanelLeftClose className="w-4 h-4" />}
        </button>
      </div>

      {/* Filter search bar (only when expanded) */}
      {!isCollapsed && (
        <div className="px-3 py-2 border-b border-border/70">
          <div className="relative">
            <Search className="w-3.5 h-3.5 text-muted-foreground absolute left-2.5 top-1/2 -translate-y-1/2" />
            <input
              type="text"
              value={query}
              onChange={(e) => setQuery(e.target.value)}
              placeholder="Filter categories..."
              className="w-full pl-8 pr-3 py-1.5 text-xs bg-surface border border-border rounded-lg text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-brand-500"
            />
          </div>
        </div>
      )}

      {/* Categories List */}
      <div className="flex-1 overflow-y-auto p-2 space-y-1">
        {/* All Sources Item */}
        <button
          type="button"
          onClick={() => onSelectSource('all')}
          title="All Categories (Combined Stream)"
          className={`w-full flex items-center ${isCollapsed ? 'justify-center p-2.5' : 'justify-between p-2'} rounded-xl text-xs text-left transition-colors ${
            selectedSource === 'all'
              ? 'bg-brand-500/15 text-brand-300 font-semibold border border-brand-500/30 shadow-sm'
              : 'text-foreground/85 hover:bg-surface-raised/80 hover:text-foreground'
          }`}
        >
          <div className="flex items-center gap-2.5 min-w-0">
            <div
              className={`p-1.5 rounded-lg shrink-0 ${
                selectedSource === 'all'
                  ? 'bg-brand-500/20 text-brand-300'
                  : 'bg-surface-raised text-muted-foreground'
              }`}
            >
              <Layers className="w-3.5 h-3.5" />
            </div>
            {!isCollapsed && (
              <div className="min-w-0">
                <span className="truncate block font-medium">All Categories</span>
                <span className="text-[10px] text-muted-foreground font-mono">Combined Stream</span>
              </div>
            )}
          </div>
          {!isCollapsed && selectedSource === 'all' && <Check className="w-3.5 h-3.5 text-brand-400 shrink-0" />}
        </button>

        {!isCollapsed && (
          <div className="pt-1.5 pb-1 px-1 text-[10px] font-semibold text-muted-foreground uppercase tracking-wider">
            Functional Logs
          </div>
        )}

        {/* 16 Functional Sources */}
        {filteredSources.map((source) => {
          const Icon = SOURCE_ICON_MAP[source.id] || FileText;
          const isSelected = selectedSource === source.id;

          return (
            <button
              key={source.id}
              type="button"
              onClick={() => onSelectSource(source.id)}
              title={`${source.name} (${source.filename})${source.sizeBytes > 0 ? ` • ${formatFileSize(source.sizeBytes)}` : ''}`}
              className={`w-full flex items-center ${isCollapsed ? 'justify-center p-2.5' : 'justify-between p-2'} rounded-xl text-xs text-left transition-colors group ${
                isSelected
                  ? 'bg-brand-500/15 text-brand-300 font-semibold border border-brand-500/30 shadow-sm'
                  : 'text-foreground/85 hover:bg-surface-raised/80 hover:text-foreground'
              }`}
            >
              <div className="flex items-center gap-2.5 min-w-0">
                <div
                  className={`p-1.5 rounded-lg shrink-0 relative ${
                    isSelected
                      ? 'bg-brand-500/20 text-brand-300'
                      : 'bg-surface-raised text-muted-foreground group-hover:text-foreground'
                  }`}
                >
                  <Icon className="w-3.5 h-3.5" />
                  {isCollapsed && (
                    <span
                      className={`absolute -bottom-0.5 -right-0.5 w-1.5 h-1.5 rounded-full ring-1 ring-slate-900 ${
                        source.available ? 'bg-emerald-400' : 'bg-slate-600'
                      }`}
                    />
                  )}
                </div>
                {!isCollapsed && (
                  <div className="min-w-0">
                    <div className="flex items-center gap-1.5">
                      <span className="truncate font-medium">{source.name}</span>
                      <span
                        className={`w-1.5 h-1.5 rounded-full shrink-0 ${
                          source.available ? 'bg-emerald-400' : 'bg-slate-600'
                        }`}
                        title={source.available ? 'Log file exists & readable' : 'No logs recorded yet'}
                      />
                    </div>
                    <div className="text-[10px] text-muted-foreground font-mono truncate flex items-center gap-1">
                      <span>{source.filename}</span>
                      {source.sizeBytes > 0 && (
                        <>
                          <span>•</span>
                          <span>{formatFileSize(source.sizeBytes)}</span>
                        </>
                      )}
                    </div>
                  </div>
                )}
              </div>
              {!isCollapsed && isSelected && <Check className="w-3.5 h-3.5 text-brand-400 shrink-0" />}
            </button>
          );
        })}

        {!isCollapsed && filteredSources.length === 0 && (
          <div className="p-4 text-center text-xs text-muted-foreground">
            No matching log sources found.
          </div>
        )}
      </div>
    </aside>
  );
};
