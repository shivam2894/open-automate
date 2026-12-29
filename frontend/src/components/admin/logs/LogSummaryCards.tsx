import React from 'react';
import {
  Layers,
  AlertCircle,
  AlertTriangle,
  Info,
  Bug,
} from 'lucide-react';
import { LogSummary } from '../../../types/logs';

interface LogSummaryCardsProps {
  summary: LogSummary | null;
  totalAvailableSources: number;
  isLoading: boolean;
  onSeverityClick?: (level: string) => void;
  activeLevels?: string[];
}

export const LogSummaryCards: React.FC<LogSummaryCardsProps> = ({
  summary,
  totalAvailableSources,
  isLoading,
  onSeverityClick,
  activeLevels = [],
}) => {
  const cards = [
    {
      id: 'total',
      label: 'Matching Events',
      value: summary ? summary.totalMatches.toLocaleString() : '0',
      icon: Layers,
      color: 'text-brand-400',
      bgColor: 'bg-brand-500/10',
      borderColor: 'border-brand-500/20',
      tooltip: `Total events matching active filters across ${totalAvailableSources} available sources`,
    },
    {
      id: 'ERROR',
      label: 'Errors & Fatal',
      value: summary ? summary.errorCount.toLocaleString() : '0',
      icon: AlertCircle,
      color: 'text-red-400',
      bgColor: 'bg-red-500/10',
      borderColor: 'border-red-500/20',
      tooltip: 'Number of ERROR and FATAL events',
      clickable: true,
      isActive: activeLevels.includes('ERROR'),
    },
    {
      id: 'WARN',
      label: 'Warnings',
      value: summary ? summary.warnCount.toLocaleString() : '0',
      icon: AlertTriangle,
      color: 'text-amber-400',
      bgColor: 'bg-amber-500/10',
      borderColor: 'border-amber-500/20',
      tooltip: 'Number of WARN events',
      clickable: true,
      isActive: activeLevels.includes('WARN'),
    },
    {
      id: 'INFO',
      label: 'Info Events',
      value: summary ? summary.infoCount.toLocaleString() : '0',
      icon: Info,
      color: 'text-sky-400',
      bgColor: 'bg-sky-500/10',
      borderColor: 'border-sky-500/20',
      tooltip: 'Number of INFO events',
      clickable: true,
      isActive: activeLevels.includes('INFO'),
    },
    {
      id: 'DEBUG',
      label: 'Debug / Trace',
      value: summary ? (summary.debugCount + summary.traceCount).toLocaleString() : '0',
      icon: Bug,
      color: 'text-muted-foreground',
      bgColor: 'bg-surface-raised/80',
      borderColor: 'border-border',
      tooltip: 'Number of DEBUG and TRACE events',
      clickable: true,
      isActive: activeLevels.includes('DEBUG') || activeLevels.includes('TRACE'),
    },
  ];

  return (
    <div className="grid grid-cols-2 sm:grid-cols-3 xl:grid-cols-5 gap-3 p-4 lg:px-6">
      {cards.map((card) => {
        const Icon = card.icon;
        const isClickable = card.clickable && onSeverityClick;

        return (
          <div
            key={card.id}
            role={isClickable ? 'button' : undefined}
            tabIndex={isClickable ? 0 : undefined}
            onClick={() => {
              if (isClickable && onSeverityClick) {
                onSeverityClick(card.id);
              }
            }}
            onKeyDown={(e) => {
              if (isClickable && onSeverityClick && (e.key === 'Enter' || e.key === ' ')) {
                e.preventDefault();
                onSeverityClick(card.id);
              }
            }}
            title={card.tooltip}
            className={`flex items-center gap-3 p-3.5 rounded-xl border bg-card/85 transition-all ${
              card.isActive
                ? 'ring-1 ring-brand-500 border-brand-500/40 shadow-sm'
                : 'border-border hover:border-border'
            } ${isClickable ? 'cursor-pointer hover:bg-slate-850 focus:outline-none focus:ring-2 focus:ring-brand-500/60' : ''}`}
          >
            <div className={`p-2.5 rounded-xl ${card.bgColor} ${card.color} border ${card.borderColor} shrink-0`}>
              <Icon className="w-4 h-4" />
            </div>
            <div className="min-w-0">
              <div className="text-[11px] font-medium text-muted-foreground truncate">
                {card.label}
              </div>
              <div className="text-lg font-bold text-foreground tracking-tight mt-0.5">
                {isLoading ? (
                  <div className="w-12 h-5 bg-surface-raised animate-pulse rounded" />
                ) : (
                  card.value
                )}
              </div>
            </div>
          </div>
        );
      })}
    </div>
  );
};
