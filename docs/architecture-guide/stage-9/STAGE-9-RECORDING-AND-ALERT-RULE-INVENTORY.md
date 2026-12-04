# STAGE-9 — Recording and Alert Rule Inventory

## 1. Recording Rules (`docker/observability/prometheus/rules/recording_rules.yml`, **27** Rules)
Group: `openautomate_observability_recording_rules` (`interval: 1m`)
1. `openautomate:controlplane_inventory_valid:bool`
2. `openautomate:controlplane_expected_targets:count`
3. `openautomate:controlplane_healthy_instances:count`
4. `openautomate:controlplane_quorum_threshold:count`
5. `openautomate:controlplane:scrape_health_ratio`
6. `openautomate:controlplane:healthy_bool`
7. `openautomate:controlplane:source_observed_bool`
8. `openautomate:controlplane:quorum_lost_proven:bool`
9. `openautomate:worker_grid_registry_source_fresh:bool`
10. `openautomate:worker_grid:registered_active`
11. `openautomate:worker_grid:intentional_decommissioned_bool`
12. `openautomate:worker_grid:active_provisioned_observed_bool`
13. `openautomate:worker_grid:available_count`
14. `openautomate:worker_fleet_raw_availability:ratio_1m`
15. `openautomate:worker_fleet_effective_availability:ratio_1m`
16. `openautomate:controlplane_observation_samples:count_30d`
17. `openautomate:controlplane_quorum_sufficiency:ratio_30d`
18. `openautomate:worker_grid_active_capacity_samples:count_30d`
19. `openautomate:worker_grid_decommissioned_samples:count_30d`
20. `openautomate:worker_grid_provisioned_window_minutes:count_30d`
21. `openautomate:worker_grid_registered_active_max:30d`
22. `openautomate:worker_grid_desired_max:30d`
23. `openautomate:slo2_telemetry_valid:bool`
24. `openautomate:worker_fleet_slo2_certification:status`
25. `openautomate:worker_individual_available:ratio_1m` (`{worker_id}`)
26. `openautomate:rabbitmq_queue_messages_ready:sum_by_type` (`{queue_type}`)
27. `openautomate:rabbitmq_queue_messages_unacknowledged:sum_by_type` (`{queue_type}`)

## 2. Alert Rules (`docker/observability/prometheus/rules/alert_rules.yml`, **20** Rules: 11 CRITICAL, 9 WARNING)
Group: `openautomate_production_alerts` (`interval: 1m`)
1. `WorkerHeartbeatLost` (`CRITICAL`, `15s`)
2. `ExecutionQueueBacklog` (`WARNING`, `5m`)
3. `OutboxRelayOldestMessageAgeWarning` (`WARNING`, `5m`) — *relies on `openautomate_outbox_oldest_message_age_seconds` (not in Java)*
4. `OutboxRelayOldestMessageAgeCritical` (`CRITICAL`, `5m`) — *relies on `openautomate_outbox_oldest_message_age_seconds` (not in Java)*
5. `OutboxDeadLetterSpike` (`WARNING`, `2m`) — *relies on `openautomate_outbox_dead_letter_total` (not in Java)*
6. `DLQArchivalFailure` (`CRITICAL`, `1m`)
7. `DLQMessagesAccumulating` (`CRITICAL`, `5m`) — *relies on `openautomate_outbox_queue_depth` (not in Java)*
8. `RabbitMQMemoryAlarm` (`CRITICAL`, `1m`)
9. `PostgresConnectionPoolExhausted` (`CRITICAL`, `2m`)
10. `PostgresDeadlockDetected` (`CRITICAL`, `1m`)
11. `ExecutionHighFailureRate` (`WARNING`, `5m`)
12. `StorageAuthorityUnresponsive` (`CRITICAL`, `15s`) — *relies on host textfile / systemd unit metrics*
13. `RedisInstanceDown` (`CRITICAL`, `1m`)
14. `AlloyTelemetryPipelineDropping` (`WARNING`, `2m`)
15. `HostDiskSpaceCritical` (`CRITICAL`, `5m`) — *relies on host `node_exporter`*
16. `ControlPlaneClusterDegraded` (`WARNING`, `1m`) — *depends on 3 Control Plane recording rules*
17. `ControlPlaneQuorumLost` (`CRITICAL`, `15s`) — *depends on `openautomate:controlplane:quorum_lost_proven:bool`*
18. `ControlPlaneInventoryUnavailable` (`WARNING`, `1m`) — *depends on `openautomate:controlplane_inventory_valid:bool`*
19. `WorkerCapacityTelemetryDisappeared` (`WARNING`, `1m`) — *depends on `openautomate:worker_grid:registered_active`*
20. `RabbitMQUnmatchedQueueDetected` (`WARNING`, `5m`) — *relies on `queue_type` relabeling*

## 3. Alertmanager Routing (`docker/observability/alertmanager/alertmanager.yml`)
- Routes all alerts (`group_wait: 10s`, `group_interval: 30s`, `repeat_interval: 4h`) to single webhook receiver `openautomate-incident-webhook` (`http://172.26.0.3:8080/api/v1/incidents/webhook` over `notification-net`, `send_resolved: true`, bearer token from `/etc/alertmanager/secrets/webhook_token`).
