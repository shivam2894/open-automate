import type { SourceReference } from '../types';
import type {
  ArtifactCategoryDef,
  DatabaseTable,
  EntityMapping,
  ForeignKeyRelationship,
  MigrationDefinition,
  QueryDefinition,
  RabbitMqExchangeDef,
  RabbitMqQueueDef,
  RedisChannel,
  RedisInstance,
  RedisKeyPattern,
  RepositoryDefinition,
  Stage6MetadataCounts,
  StorageSystemRow,
} from './databaseStorageTypes';
import { DATABASE_OVERVIEW_META } from './entityRepositoryCatalog';

export interface Stage6ValidationResult {
  valid: boolean;
  errors: string[];
  counts: Stage6MetadataCounts;
}

export function computeStage6MetadataCounts(params: {
  tables: readonly DatabaseTable[];
  foreignKeys: readonly ForeignKeyRelationship[];
  entities: readonly EntityMapping[];
  repositories: readonly RepositoryDefinition[];
  queries: readonly QueryDefinition[];
  migrations: readonly MigrationDefinition[];
  redisInstances: readonly RedisInstance[];
  redisKeyPatterns: readonly RedisKeyPattern[];
  redisChannels: readonly RedisChannel[];
  rabbitMqExchanges: readonly RabbitMqExchangeDef[];
  rabbitMqQueues: readonly RabbitMqQueueDef[];
  artifactCategories: readonly ArtifactCategoryDef[];
  storageSystems: readonly StorageSystemRow[];
}): Stage6MetadataCounts {
  const sources = new Set<string>();
  const tests = new Set<string>();

  const addRef = (r: SourceReference) => sources.add(`${r.path}#${r.symbol ?? ''}`);

  let columns = 0;
  let indexes = 0;
  for (const t of params.tables) {
    columns += t.columns.length;
    indexes += t.indexes.length;
    sources.add(`${t.migrationFile}#${t.name}`);
  }
  for (const e of params.entities) addRef(e.sourceRef);
  for (const r of params.repositories) {
    addRef(r.sourceRef);
    for (const t of r.testRefs) tests.add(t.path);
  }
  for (const q of params.queries) {
    addRef(q.sourceRef);
    for (const t of q.testRefs) tests.add(t.path);
  }
  for (const m of params.migrations) {
    addRef(m.sourceRef);
    for (const t of m.testRefs) tests.add(t.path);
  }
  for (const ri of params.redisInstances) ri.sourceRefs.forEach(addRef);
  for (const rk of params.redisKeyPatterns) addRef(rk.sourceRef);
  for (const rc of params.redisChannels) addRef(rc.sourceRef);
  for (const ex of params.rabbitMqExchanges) addRef(ex.sourceRef);
  for (const q of params.rabbitMqQueues) addRef(q.sourceRef);
  for (const ac of params.artifactCategories) ac.sourceRefs.forEach(addRef);
  for (const ss of params.storageSystems) ss.sourceRefs.forEach(addRef);

  return {
    tables: params.tables.length,
    columns,
    indexes,
    foreignKeys: params.foreignKeys.length,
    triggers: DATABASE_OVERVIEW_META.triggers.length,
    entities: params.entities.length,
    repositories: params.repositories.length,
    queries: params.queries.length,
    migrations: params.migrations.length,
    redisInstances: params.redisInstances.length,
    redisKeyPatterns: params.redisKeyPatterns.length,
    redisChannels: params.redisChannels.length,
    rabbitMqExchanges: params.rabbitMqExchanges.length,
    rabbitMqQueues: params.rabbitMqQueues.length,
    artifactCategories: params.artifactCategories.length,
    storageSystems: params.storageSystems.length,
    uniqueSourceRefs: sources.size,
    uniqueTestRefs: tests.size,
  };
}

export function validateStage6Metadata(params: {
  tables: readonly DatabaseTable[];
  foreignKeys: readonly ForeignKeyRelationship[];
  entities: readonly EntityMapping[];
  repositories: readonly RepositoryDefinition[];
  queries: readonly QueryDefinition[];
  migrations: readonly MigrationDefinition[];
  redisInstances: readonly RedisInstance[];
  redisKeyPatterns: readonly RedisKeyPattern[];
  redisChannels: readonly RedisChannel[];
  rabbitMqExchanges: readonly RabbitMqExchangeDef[];
  rabbitMqQueues: readonly RabbitMqQueueDef[];
  artifactCategories: readonly ArtifactCategoryDef[];
  storageSystems: readonly StorageSystemRow[];
}): Stage6ValidationResult {
  const errors: string[] = [];

  const tableByName = new Map<string, DatabaseTable>();
  const tableIds = new Set<string>();
  for (const t of params.tables) {
    if (tableIds.has(t.id)) errors.push(`Duplicate DatabaseTable id '${t.id}'`);
    tableIds.add(t.id);
    if (tableByName.has(t.name)) errors.push(`Duplicate table name '${t.name}'`);
    tableByName.set(t.name, t);

    const colNames = new Set<string>();
    for (const c of t.columns) {
      if (colNames.has(c.name)) errors.push(`Table '${t.name}': duplicate column '${c.name}'`);
      colNames.add(c.name);
    }
  }

  for (const fk of params.foreignKeys) {
    const fromTbl = tableByName.get(fk.fromTable);
    const toTbl = tableByName.get(fk.toTable);
    if (!fromTbl) errors.push(`FK '${fk.id}': unknown fromTable '${fk.fromTable}'`);
    if (!toTbl) errors.push(`FK '${fk.id}': unknown toTable '${fk.toTable}'`);
    if (fromTbl) {
      const fromCols = fk.fromColumn.split(',').map((s) => s.trim()).filter(Boolean);
      for (const col of fromCols) {
        if (!fromTbl.columns.some((c) => c.name === col)) {
          errors.push(`FK '${fk.id}': missing fromColumn '${fk.fromTable}.${col}'`);
        }
      }
    }
    if (toTbl) {
      const toCols = fk.toColumn.split(',').map((s) => s.trim()).filter(Boolean);
      for (const col of toCols) {
        if (!toTbl.columns.some((c) => c.name === col)) {
          errors.push(`FK '${fk.id}': missing toColumn '${fk.toTable}.${col}'`);
        }
      }
    }
  }

  for (const ent of params.entities) {
    if (!tableByName.has(ent.tableName)) {
      errors.push(`Entity '${ent.className}': unknown table '${ent.tableName}'`);
    }
  }

  for (const repo of params.repositories) {
    for (const tn of repo.tableNames) {
      if (!tableByName.has(tn)) errors.push(`Repository '${repo.name}': unknown table '${tn}'`);
    }
  }

  for (const q of params.queries) {
    for (const tn of q.tablesAccessed) {
      if (!tableByName.has(tn)) errors.push(`Query '${q.name}': unknown table '${tn}'`);
    }
  }

  const redisInstIds = new Set(params.redisInstances.map((i) => i.id));
  for (const rk of params.redisKeyPatterns) {
    if (!redisInstIds.has(rk.instanceId)) {
      errors.push(`RedisKeyPattern '${rk.id}': unknown instanceId '${rk.instanceId}'`);
    }
  }
  for (const rc of params.redisChannels) {
    if (!redisInstIds.has(rc.instanceId)) {
      errors.push(`RedisChannel '${rc.id}': unknown instanceId '${rc.instanceId}'`);
    }
  }

  const exNames = new Set(params.rabbitMqExchanges.map((e) => e.name));
  for (const rq of params.rabbitMqQueues) {
    if (!exNames.has(rq.exchangeName)) {
      errors.push(`RabbitMqQueue '${rq.name}': unknown exchangeName '${rq.exchangeName}'`);
    }
  }

  for (const ac of params.artifactCategories) {
    if (!tableByName.has(ac.metadataTable)) {
      errors.push(`ArtifactCategory '${ac.id}': unknown metadataTable '${ac.metadataTable}'`);
    }
  }

  return {
    valid: errors.length === 0,
    errors,
    counts: computeStage6MetadataCounts(params),
  };
}
