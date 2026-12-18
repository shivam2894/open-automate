import React, { useMemo, useState } from 'react';
import {
  Background,
  BackgroundVariant,
  Controls,
  Handle,
  MarkerType,
  Position,
  ReactFlow,
  type Edge,
  type Node,
  type NodeProps,
} from '@xyflow/react';
import {
  DarkMiniMap,
  SMART_EDGE_TYPES,
  enhanceSmartEdges,
  useDraggableFlowState,
} from './shared/SmartFlowPrimitives';
import { FileText, Network, Radio, Search } from 'lucide-react';
import {
  EVENT_DEFINITIONS,
  MESSAGING_ENDPOINTS,
  MESSAGING_RELATIONSHIPS,
  type EventDefinition,
  type LearningLevel,
  type MessagingEndpoint,
} from '../../../data/architecture-guide';
import { SourceRefList } from './SourceRefList';

interface MessagingExplorerProps {
  selectedEventId: string | null;
  onSelectEvent: (eventId: string | null) => void;
  learningLevel: LearningLevel;
  reducedMotion: boolean;
  onOpenArchitectureComponent: (componentId: string) => void;
}

type EndpointNodeData = {
  endpoint: MessagingEndpoint;
  isSelected: boolean;
};

const EndpointNodeCard: React.FC<NodeProps<Node<EndpointNodeData>>> = ({ data }) => {
  const { endpoint, isSelected } = data;
  return (
    <div
      className={`rounded-xl border px-3 py-2 min-w-[195px] max-w-[235px] text-left transition-colors ${
        isSelected
          ? 'border-primary bg-primary/15 shadow-md ring-2 ring-primary/40'
          : 'border-border/80 bg-surface hover:border-primary/50'
      }`}
    >
      <Handle type="target" position={Position.Left} className="!bg-primary !w-2 !h-2" />
      <div className="text-[10px] font-mono uppercase tracking-wider text-sky-400">
        {endpoint.kind}
      </div>
      <div className="text-xs font-semibold text-foreground mt-0.5 break-all">
        {endpoint.name}
      </div>
      <Handle type="source" position={Position.Right} className="!bg-primary !w-2 !h-2" />
    </div>
  );
};

const nodeTypes = { msgEndpoint: EndpointNodeCard };

export const MessagingExplorer: React.FC<MessagingExplorerProps> = ({
  selectedEventId,
  onSelectEvent,
  learningLevel,
  reducedMotion,
  onOpenArchitectureComponent,
}) => {
  const [searchQuery, setSearchQuery] = useState('');
  const [mechanismFilter, setMechanismFilter] = useState<string>('all');
  const [selectedEndpointId, setSelectedEndpointId] = useState<string>(
    MESSAGING_ENDPOINTS[0]?.id ?? ''
  );

  const filteredEvents = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    return EVENT_DEFINITIONS.filter((ev) => {
      if (mechanismFilter !== 'all' && ev.deliveryMechanism !== mechanismFilter) return false;
      if (!q) return true;
      return (
        ev.name.toLowerCase().includes(q) ||
        ev.purpose.toLowerCase().includes(q) ||
        (ev.exchangeName ?? '').toLowerCase().includes(q) ||
        (ev.queueName ?? '').toLowerCase().includes(q) ||
        (ev.routingKey ?? '').toLowerCase().includes(q) ||
        (ev.stompDestination ?? '').toLowerCase().includes(q) ||
        ev.relatedTables.some((t) => t.toLowerCase().includes(q))
      );
    });
  }, [searchQuery, mechanismFilter]);

  const activeEvent: EventDefinition | undefined =
    EVENT_DEFINITIONS.find((e) => e.id === selectedEventId) ?? filteredEvents[0];

  const selectedEndpoint = MESSAGING_ENDPOINTS.find((ep) => ep.id === selectedEndpointId);

  const computedNodes: Node<EndpointNodeData>[] = useMemo(
    () =>
      MESSAGING_ENDPOINTS.map((ep) => ({
        id: ep.id,
        type: 'msgEndpoint',
        draggable: true,
        position: {
          x: Math.round(ep.position.x * 1.42),
          y: Math.round(ep.position.y * 1.35),
        },
        data: {
          endpoint: ep,
          isSelected: ep.id === selectedEndpointId,
        },
      })),
    [selectedEndpointId]
  );

  const computedEdges: Edge[] = useMemo(
    () =>
      enhanceSmartEdges(
        MESSAGING_RELATIONSHIPS.map((rel) => {
          const highlighted =
            rel.fromEndpointId === selectedEndpointId || rel.toEndpointId === selectedEndpointId;
          const fullLabel = rel.routingKeyOrChannel
            ? `${rel.mechanism}: ${rel.routingKeyOrChannel}`
            : rel.mechanism;
          return {
            id: rel.id,
            source: rel.fromEndpointId,
            target: rel.toEndpointId,
            label: fullLabel,
            animated: !reducedMotion && highlighted,
            markerEnd: {
              type: MarkerType.ArrowClosed,
              color: highlighted ? '#38bdf8' : '#64748b',
            },
            style: {
              stroke: highlighted ? '#38bdf8' : '#64748b',
              strokeWidth: highlighted ? 2.2 : 1.5,
            },
            data: { fullLabel, isSelected: highlighted },
          };
        }),
        { pathStyle: 'bezier' }
      ),
    [selectedEndpointId, reducedMotion]
  );

  const { nodes: rfNodes, edges: rfEdges, onNodesChange, onEdgesChange } =
    useDraggableFlowState(computedNodes, computedEdges, 'messaging');

  return (
    <div className="space-y-5">
      {/* Search & Filter */}
      <div className="rounded-xl border border-border/80 bg-[var(--surface-card-muted)] p-4 space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <h3 className="text-base font-semibold text-foreground flex items-center gap-2">
              <Radio className="w-4 h-4 text-sky-400" aria-hidden="true" />
              Event, Outbox, RabbitMQ & STOMP Explorer
            </h3>
            <p className="text-xs text-muted-foreground mt-0.5">
              {learningLevel === 'understand'
                ? 'Shows how OpenAutomate uses PostgreSQL SKIP LOCKED for worker polling, Transactional Outbox + RabbitMQ for durable events, and Redis Pub/Sub + STOMP for live UI streaming.'
                : 'Verified RabbitMQ exchanges/quorum queues, OutboxRelayService, ControlPlaneInboxConsumer manual ack/DLQ, Redis State Pub/Sub, and HTTP/SKIP LOCKED polling.'}
            </p>
          </div>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <div className="relative flex-1 min-w-[220px]">
            <Search
              className="w-3.5 h-3.5 text-muted-foreground absolute left-3 top-1/2 -translate-y-1/2"
              aria-hidden="true"
            />
            <input
              type="search"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder="Search events, exchanges, queues, routing keys, tables..."
              aria-label="Search messaging events and topology"
              className="w-full rounded-lg border border-border/80 bg-background/80 pl-8 pr-3 py-1.5 text-xs text-foreground placeholder:text-muted-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary"
            />
          </div>

          <select
            value={mechanismFilter}
            onChange={(e) => setMechanismFilter(e.target.value)}
            aria-label="Filter by delivery mechanism"
            className="rounded-lg border border-border/80 bg-background/80 px-2.5 py-1.5 text-xs text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary"
          >
            <option value="all">All Mechanisms ({EVENT_DEFINITIONS.length})</option>
            <option value="transactional-outbox">Transactional Outbox</option>
            <option value="rabbitmq-quorum">RabbitMQ Quorum Queue</option>
            <option value="redis-pubsub-stomp">Redis Pub/Sub + STOMP</option>
            <option value="db-skip-locked-poll">DB SKIP LOCKED Poll</option>
          </select>
        </div>
      </div>

      {/* Full-Width Topology Diagram + Below-Graph Inspector */}
      <div className="space-y-4">
        <div className="w-full space-y-3">
          <div
            className="h-[440px] w-full rounded-xl border border-border/80 bg-background/70 overflow-hidden"
            aria-label="Messaging topology diagram"
          >
            <ReactFlow
              nodes={rfNodes}
              edges={rfEdges}
              nodeTypes={nodeTypes}
              edgeTypes={SMART_EDGE_TYPES}
              onNodesChange={onNodesChange}
              onEdgesChange={onEdgesChange}
              nodesDraggable
              fitView
              onNodeClick={(_, node) => setSelectedEndpointId(node.id)}
              proOptions={{ hideAttribution: true }}
            >
              <Background variant={BackgroundVariant.Dots} gap={22} size={1.2} color="#334155" />
              <Controls showInteractive={false} />
              <DarkMiniMap />
            </ReactFlow>
          </div>

          {/* Keyboard-accessible Topology Node Selector */}
          <div className="flex flex-wrap gap-1.5">
            {MESSAGING_ENDPOINTS.map((ep) => (
              <button
                key={ep.id}
                type="button"
                onClick={() => setSelectedEndpointId(ep.id)}
                aria-pressed={ep.id === selectedEndpointId}
                className={`rounded-md border px-2 py-1 text-[11px] font-mono cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary ${
                  ep.id === selectedEndpointId
                    ? 'border-primary bg-primary/15 text-primary font-semibold'
                    : 'border-border/70 bg-[var(--surface-card-muted)] text-muted-foreground hover:text-foreground'
                }`}
              >
                {ep.name}
              </button>
            ))}
          </div>

          {/* Textual Equivalent */}
          <div
            className="rounded-xl border border-border/80 bg-[var(--surface-card-muted)] p-4 space-y-2"
            role="region"
            aria-label="Textual equivalent of messaging topology"
          >
            <h4 className="text-xs font-semibold uppercase tracking-wider text-muted-foreground flex items-center gap-1.5">
              <FileText className="w-3.5 h-3.5" aria-hidden="true" />
              Textual Messaging Topology
            </h4>
            <ul className="space-y-1 text-xs text-foreground/90 list-disc list-inside">
              {MESSAGING_RELATIONSHIPS.map((rel) => {
                const fromEp = MESSAGING_ENDPOINTS.find((e) => e.id === rel.fromEndpointId)?.name;
                const toEp = MESSAGING_ENDPOINTS.find((e) => e.id === rel.toEndpointId)?.name;
                return (
                  <li key={rel.id}>
                    <span className="font-mono text-sky-700 dark:text-sky-300">
                      {fromEp} → {toEp}
                    </span>{' '}
                    [{rel.mechanism}
                    {rel.routingKeyOrChannel ? `: ${rel.routingKeyOrChannel}` : ''}] — {rel.description}
                  </li>
                );
              })}
            </ul>
          </div>
        </div>

        {/* Endpoint Inspector + Event List & Detail (below graph) */}
        <div className="w-full space-y-4">
          {selectedEndpoint && (
            <div
              className="rounded-xl border border-border/80 bg-[var(--surface-card-muted)] p-4 space-y-2.5"
              role="region"
              aria-label="Selected topology endpoint inspector"
            >
              <div className="flex items-start justify-between gap-2">
                <div>
                  <span className="text-[10px] font-mono uppercase text-sky-400">
                    {selectedEndpoint.kind} • {selectedEndpoint.evidenceStatus}
                  </span>
                  <h4 className="text-sm font-semibold text-foreground break-all">
                    {selectedEndpoint.name}
                  </h4>
                </div>
                {selectedEndpoint.componentId && (
                  <button
                    type="button"
                    onClick={() => onOpenArchitectureComponent(selectedEndpoint.componentId!)}
                    className="inline-flex items-center gap-1 rounded border border-border bg-background/70 px-2 py-1 text-[11px] text-foreground hover:border-primary/50 cursor-pointer"
                  >
                    <Network className="w-3 h-3" aria-hidden="true" />
                    Component
                  </button>
                )}
              </div>
              <p className="text-xs text-foreground/90">{selectedEndpoint.description}</p>
              <div className="text-[11px] font-mono text-muted-foreground bg-background/60 rounded p-2 border border-border/60">
                {selectedEndpoint.durabilityOrConfig}
              </div>
              <SourceRefList refs={selectedEndpoint.sourceRefs} />
            </div>
          )}

          {/* Event Definitions List */}
          <div className="rounded-xl border border-border/80 bg-[var(--surface-card-muted)] p-4 space-y-3">
            <div className="text-xs font-semibold uppercase tracking-wider text-muted-foreground">
              Verified Events & Channels ({filteredEvents.length})
            </div>

            {filteredEvents.length === 0 ? (
              <div className="rounded-lg border border-border/60 bg-background/50 p-4 text-center text-xs text-muted-foreground">
                No messaging events match "{searchQuery}". Clear the search or mechanism filter.
              </div>
            ) : (
              <div className="space-y-1.5">
                {filteredEvents.map((ev) => {
                  const isActive = activeEvent?.id === ev.id;
                  return (
                    <button
                      key={ev.id}
                      type="button"
                      onClick={() => onSelectEvent(ev.id)}
                      className={`w-full text-left rounded-lg border p-2.5 cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary ${
                        isActive
                          ? 'border-primary bg-primary/15'
                          : 'border-border/70 bg-background/60 hover:border-primary/40'
                      }`}
                    >
                      <div className="text-xs font-semibold text-foreground">{ev.name}</div>
                      <div className="text-[11px] text-muted-foreground mt-0.5">
                        {ev.deliveryMechanism}
                        {ev.queueName ? ` • ${ev.queueName}` : ''}
                        {ev.stompDestination ? ` • ${ev.stompDestination}` : ''}
                      </div>
                    </button>
                  );
                })}
              </div>
            )}

            {activeEvent && (
              <div
                className="pt-3 border-t border-border/60 space-y-2 text-xs"
                role="region"
                aria-label="Event detail inspector"
              >
                <div className="font-semibold text-foreground">{activeEvent.name}</div>
                <p className="text-foreground/90">{activeEvent.purpose}</p>
                <dl className="space-y-1.5 text-[11px]">
                  <div>
                    <dt className="font-semibold text-muted-foreground">Trigger:</dt>
                    <dd className="text-foreground/90">{activeEvent.trigger}</dd>
                  </div>
                  <div>
                    <dt className="font-semibold text-muted-foreground">Payload:</dt>
                    <dd className="text-foreground/90">{activeEvent.payloadStructure}</dd>
                  </div>
                  <div>
                    <dt className="font-semibold text-muted-foreground">Persistence & Ack:</dt>
                    <dd className="text-foreground/90">{activeEvent.persistenceBehavior}</dd>
                  </div>
                  <div>
                    <dt className="font-semibold text-muted-foreground">Retry & Failure:</dt>
                    <dd className="text-foreground/90">
                      {activeEvent.retryBehavior} {activeEvent.failureHandling}
                    </dd>
                  </div>
                  <div>
                    <dt className="font-semibold text-muted-foreground">Idempotency:</dt>
                    <dd className="text-foreground/90">{activeEvent.idempotencyBehavior}</dd>
                  </div>
                </dl>
                <SourceRefList refs={activeEvent.sourceRefs} />
              </div>
            )}
          </div>
        </div>
      </div>
    </div>
  );
};
