import React from 'react';
import { FileKey2, LockKeyhole } from 'lucide-react';
import type {
  EncryptionDefinition,
  SecretDefinition,
} from '../../../../data/architecture-guide';
import { SourceRefList } from '../SourceRefList';

interface SecretsEncryptionExplorerProps {
  secrets: readonly SecretDefinition[];
  encryptions: readonly EncryptionDefinition[];
}

export const SecretsEncryptionExplorer: React.FC<SecretsEncryptionExplorerProps> = ({
  secrets,
  encryptions,
}) => {
  return (
    <div className="space-y-6" data-testid="stage7-secrets-explorer">
      {/* Hashing vs Encryption vs Encoding */}
      <div className="rounded-xl border border-border bg-card/85 p-4 space-y-3">
        <div className="flex items-center gap-2 text-sm font-semibold text-foreground">
          <LockKeyhole className="h-4 w-4 text-violet-400" />
          Hashing vs. Authenticated Encryption vs. Encoding
        </div>
        <div className="grid gap-3 md:grid-cols-2">
          {encryptions.map((e) => (
            <div
              key={e.id}
              className="rounded-lg border border-border bg-surface/80 p-3.5 space-y-2 text-xs"
            >
              <div className="flex items-center justify-between gap-2">
                <span className="font-semibold text-foreground">{e.name}</span>
                <span className="rounded bg-violet-500/15 px-2 py-0.5 text-[10px] text-violet-700 dark:text-violet-300">
                  {e.kind}
                </span>
              </div>
              <div className="font-mono text-sky-700 dark:text-sky-300">{e.algorithm}</div>
              <div className="text-foreground/85">Keys/Salt: {e.keyOrSaltHandling}</div>
              <div className="text-emerald-700 dark:text-emerald-300/90">Protects: {e.whatItProtects}</div>
              <div className="text-amber-700 dark:text-amber-300/90">Does NOT protect: {e.whatItDoesNotProtect}</div>
              <SourceRefList refs={e.sourceRefs} />
            </div>
          ))}
        </div>
      </div>

      {/* Secret Classification */}
      <div className="rounded-xl border border-border bg-card/85 p-4 space-y-3">
        <div className="flex items-center gap-2 text-sm font-semibold text-foreground">
          <FileKey2 className="h-4 w-4 text-amber-400" />
          Secret Classification Catalog (Symbolic / Redacted Only)
        </div>
        <div className="space-y-3">
          {secrets.map((s) => (
            <div
              key={s.id}
              className="rounded-lg border border-border bg-surface/80 p-3.5 space-y-1.5 text-xs"
            >
              <div className="flex flex-wrap items-center justify-between gap-2">
                <span className="font-semibold text-foreground">{s.secretCategory}</span>
                <span className="text-muted-foreground">Owner: {s.owner}</span>
              </div>
              <div className="text-foreground/85">Storage: {s.creationAndStorage}</div>
              <div className="text-foreground/85">Consumer: {s.runtimeConsumer}</div>
              <div className="text-muted-foreground">Rotation: {s.rotationOrRevocation}</div>
              <div className="text-amber-700 dark:text-amber-300/90">Exposure Risk: {s.exposureRisk}</div>
              <SourceRefList refs={s.sourceRefs} />
            </div>
          ))}
        </div>
      </div>
    </div>
  );
};
