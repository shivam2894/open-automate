import { useCallback, useEffect, useRef, useState } from 'react';
import { api, ApiClientError } from '../api/client';
import type {
  ExtensionSpyStatus,
  InspectedElementMetadata,
  LocatorCandidate,
  LocatorStrategy,
  StagedTestObject,
  TestObject,
} from '../types';
import { mapStagedObjectToCreatePayload, normalizeCandidate, ObjectMappingError } from '../utils/objectMapper';

export type PairingStatus = 'UNPAIRED' | 'PAIRING_PENDING' | 'PAIRED' | 'REJECTED' | 'ERROR';

export type ExtensionConnectionState =
  | 'NOT_DETECTED'
  | 'DETECTED_UNPAIRED'
  | 'PAIRING_PENDING'
  | 'PAIRED'
  | 'CONNECTION_LOST';

export interface ExtensionBridgeState {
  isExtensionDetected: boolean;
  pairingStatus: PairingStatus;
  connectionState: ExtensionConnectionState;
  pairedOrigin: string | null;
  pairedProjectId: string | null;
  extensionVersion: string | null;
  errorMessage: string | null;
  isPairingLoading: boolean;

  // Phase E4: Object Spy & Local Staging
  spyStatus: ExtensionSpyStatus;
  activeSpyTabId: number | null;
  activeSpyUrl: string | null;
  inspectedElement: InspectedElementMetadata | null;
  locatorCandidates: LocatorCandidate[];
  suggestedObjectName: string | null;
  stagedObjects: StagedTestObject[];

  // Phase E5A: REST Persistence State
  savingObjectIds: string[];

  // Phase E5B: Web Recorder State
  recorderStatus: 'IDLE' | 'RECORDING' | 'PAUSED' | 'STOPPED' | 'ERROR';
  activeRecorderSessionId: string | null;
  activeRecorderUrl: string | null;
  recorderSteps: any[];
}

function loadInitialStagedObjects(projectId?: string | null): StagedTestObject[] {
  if (typeof window === 'undefined') return [];
  try {
    const raw = sessionStorage.getItem(`openautomate_staged_objects_${projectId || 'default'}`);
    if (raw) {
      const parsed = JSON.parse(raw);
      if (Array.isArray(parsed)) return parsed;
    }
  } catch { }
  return [];
}

export function useExtensionBridge(activeProjectId?: string | null, activeProjectName?: string | null) {
  const [state, setState] = useState<ExtensionBridgeState>(() => ({
    isExtensionDetected: false,
    pairingStatus: 'UNPAIRED',
    connectionState: 'NOT_DETECTED',
    pairedOrigin: null,
    pairedProjectId: null,
    extensionVersion: null,
    errorMessage: null,
    isPairingLoading: false,

    // Phase E4 defaults
    spyStatus: 'IDLE',
    activeSpyTabId: null,
    activeSpyUrl: null,
    inspectedElement: null,
    locatorCandidates: [],
    suggestedObjectName: null,
    stagedObjects: loadInitialStagedObjects(activeProjectId),
    savingObjectIds: [],

    // Phase E5B defaults
    recorderStatus: 'IDLE',
    activeRecorderSessionId: null,
    activeRecorderUrl: null,
    recorderSteps: [],
  }));

  const pingTimeoutTimerRef = useRef<number | null>(null);
  const wasEverDetectedRef = useRef<boolean>(false);
  const isMountedRef = useRef<boolean>(true);

  const pendingRequestsRef = useRef<Map<string, {
    resolve: (val: any) => void;
    timer: number;
  }>>(new Map());

  const activeProjectIdRef = useRef<string | null | undefined>(activeProjectId);
  activeProjectIdRef.current = activeProjectId;

  const stagedObjectsRef = useRef<StagedTestObject[]>(state.stagedObjects);
  stagedObjectsRef.current = state.stagedObjects;

  const savingObjectIdsRef = useRef<Set<string>>(new Set());

  // Helper to persist staged objects to session memory
  const persistStaged = useCallback(
    (objs: StagedTestObject[], targetProjId?: string | null) => {
      if (typeof window === 'undefined') return;
      try {
        const pId = targetProjId !== undefined ? targetProjId : activeProjectId;
        sessionStorage.setItem(
          `openautomate_staged_objects_${pId || 'default'}`,
          JSON.stringify(objs)
        );
      } catch { }
    },
    [activeProjectId]
  );

  // E4-R1-D (STG-01): Synchronize staged objects when activeProjectId switches in React SPA
  useEffect(() => {
    setState((prev) => ({
      ...prev,
      stagedObjects: loadInitialStagedObjects(activeProjectId),
    }));
  }, [activeProjectId]);

  // Helper to post exact-origin messages
  const postToBridge = useCallback((type: string, payload: Record<string, unknown> = {}) => {
    if (typeof window === 'undefined') return '';
    const requestId = 'req_' + Date.now() + '_' + Math.random().toString(36).slice(2, 9);
    const envelope = {
      source: 'OPENAUTOMATE_WEBAPP',
      type,
      version: '1.0.0',
      requestId,
      timestamp: Date.now(),
      payload,
    };

    window.postMessage(envelope, window.location.origin);
    return requestId;
  }, []);

  // Ping extension presence with bounded 2,500ms timeout
  const ping = useCallback(() => {
    postToBridge('PING_EXTENSION');

    if (typeof window !== 'undefined') {
      if (pingTimeoutTimerRef.current !== null) {
        window.clearTimeout(pingTimeoutTimerRef.current);
      }
      pingTimeoutTimerRef.current = window.setTimeout(() => {
        if (!isMountedRef.current) return;
        setState((prev) => {
          // If extension was previously detected/healthy, transition to CONNECTION_LOST; otherwise NOT_DETECTED
          const nextConnectionState: ExtensionConnectionState = wasEverDetectedRef.current
            ? 'CONNECTION_LOST'
            : 'NOT_DETECTED';
          return {
            ...prev,
            isExtensionDetected: false,
            connectionState: nextConnectionState,
          };
        });
      }, 2500);
    }
  }, [postToBridge]);

  // Request pairing
  const requestPairing = useCallback((projectId?: string, projectName?: string) => {
    return new Promise<{ success: boolean; message?: string }>((resolve) => {
      if (state.isPairingLoading) {
        resolve({ success: false, message: 'Pairing request already in progress' });
        return;
      }

      setState((prev) => ({
        ...prev,
        isPairingLoading: true,
        pairingStatus: 'PAIRING_PENDING',
        connectionState: 'PAIRING_PENDING',
        errorMessage: null,
      }));

      const targetProjectId = projectId || activeProjectId || undefined;
      const targetProjectName = projectName || activeProjectName || undefined;

      const reqId = postToBridge('PAIR_REQUEST', {
        projectId: targetProjectId,
        projectName: targetProjectName,
      });

      // Bounded timeout (10 seconds for initial response)
      const timer = window.setTimeout(() => {
        pendingRequestsRef.current.delete(reqId);
        setState((prev) => ({
          ...prev,
          isPairingLoading: false,
          pairingStatus: 'UNPAIRED',
          connectionState: wasEverDetectedRef.current ? 'DETECTED_UNPAIRED' : 'NOT_DETECTED',
          errorMessage: 'Pairing request timed out. Please check your extension.',
        }));
        resolve({ success: false, message: 'Request timed out' });
      }, 10_000);

      pendingRequestsRef.current.set(reqId, { resolve, timer });
    });
  }, [state.isPairingLoading, activeProjectId, activeProjectName, postToBridge]);

  // Unpair
  const unpair = useCallback(() => {
    return new Promise<{ success: boolean }>((resolve) => {
      setState((prev) => ({ ...prev, isPairingLoading: true }));
      const reqId = postToBridge('UNPAIR_REQUEST');

      const timer = window.setTimeout(() => {
        pendingRequestsRef.current.delete(reqId);
        setState((prev) => ({
          ...prev,
          isPairingLoading: false,
          pairingStatus: 'UNPAIRED',
          connectionState: 'DETECTED_UNPAIRED',
          pairedOrigin: null,
          pairedProjectId: null,
        }));
        resolve({ success: true });
      }, 5_000);

      pendingRequestsRef.current.set(reqId, {
        resolve: () => resolve({ success: true }),
        timer,
      });
    });
  }, [postToBridge]);

  // Cancel pending pairing challenge without destroying active session
  const cancelPairing = useCallback(() => {
    return new Promise<{ success: boolean }>((resolve) => {
      setState((prev) => ({
        ...prev,
        isPairingLoading: false,
        pairingStatus: prev.pairedOrigin ? 'PAIRED' : 'UNPAIRED',
        connectionState: prev.pairedOrigin ? 'PAIRED' : 'DETECTED_UNPAIRED',
        errorMessage: null,
      }));
      postToBridge('PAIR_CANCEL');
      resolve({ success: true });
    });
  }, [postToBridge]);

  // ==========================================
  // Phase E4: Object Spy Operations
  // ==========================================

  const startSpy = useCallback((targetUrl: string, tabId?: number) => {
    return new Promise<{ success: boolean; data?: any; error?: string }>((resolve) => {
      const cleanUrl = targetUrl.trim();
      if (!cleanUrl) {
        resolve({ success: false, error: 'Target URL is required to start Object Spy' });
        return;
      }

      try {
        const parsed = new URL(cleanUrl);
        if (parsed.protocol !== 'http:' && parsed.protocol !== 'https:') {
          resolve({ success: false, error: 'Only http:// and https:// URLs can be inspected.' });
          return;
        }
      } catch {
        resolve({ success: false, error: 'Please enter a valid URL (e.g. https://www.saucedemo.com/)' });
        return;
      }

      if (state.pairingStatus !== 'PAIRED') {
        resolve({ success: false, error: 'Extension is not paired with this project. Please pair first.' });
        return;
      }

      const reqId = postToBridge('SPY_START', {
        targetUrl: cleanUrl,
        tabId,
        projectId: activeProjectId || undefined,
      });

      const timer = window.setTimeout(() => {
        pendingRequestsRef.current.delete(reqId);
        resolve({ success: false, error: 'Object Spy start request timed out after 25s' });
      }, 25_000);

      pendingRequestsRef.current.set(reqId, {
        resolve: (res: any) => {
          if (res.success) {
            setState((prev) => ({
              ...prev,
              spyStatus: 'INSPECTING',
              activeSpyTabId: res.data?.tabId || null,
              activeSpyUrl: res.data?.targetUrl || cleanUrl,
              inspectedElement: null,
              locatorCandidates: [],
              suggestedObjectName: null,
            }));
          }
          resolve(res);
        },
        timer,
      });
    });
  }, [activeProjectId, postToBridge, state.pairingStatus]);

  const stopSpy = useCallback(() => {
    return new Promise<{ success: boolean; error?: string }>((resolve) => {
      const reqId = postToBridge('SPY_STOP');
      const timer = window.setTimeout(() => {
        pendingRequestsRef.current.delete(reqId);
        setState((prev) => ({
          ...prev,
          spyStatus: 'IDLE',
          inspectedElement: null,
          locatorCandidates: [],
          suggestedObjectName: null,
        }));
        resolve({ success: true });
      }, 5_000);

      pendingRequestsRef.current.set(reqId, {
        resolve: (res: any) => {
          setState((prev) => ({
            ...prev,
            spyStatus: 'IDLE',
            inspectedElement: null,
            locatorCandidates: [],
            suggestedObjectName: null,
          }));
          resolve(res);
        },
        timer,
      });
    });
  }, [postToBridge]);

  const pauseSpy = useCallback(() => {
    return new Promise<{ success: boolean; error?: string }>((resolve) => {
      const reqId = postToBridge('SPY_PAUSE');
      const timer = window.setTimeout(() => {
        pendingRequestsRef.current.delete(reqId);
        resolve({ success: false, error: 'Object Spy pause timed out' });
      }, 5_000);

      pendingRequestsRef.current.set(reqId, {
        resolve: (res: any) => {
          if (res.success) {
            setState((prev) => ({ ...prev, spyStatus: 'PAUSED' }));
          }
          resolve(res);
        },
        timer,
      });
    });
  }, [postToBridge]);

  const resumeSpy = useCallback(() => {
    return new Promise<{ success: boolean; error?: string }>((resolve) => {
      const reqId = postToBridge('SPY_RESUME');
      const timer = window.setTimeout(() => {
        pendingRequestsRef.current.delete(reqId);
        resolve({ success: false, error: 'Object Spy resume timed out' });
      }, 5_000);

      pendingRequestsRef.current.set(reqId, {
        resolve: (res: any) => {
          if (res.success) {
            setState((prev) => ({ ...prev, spyStatus: 'INSPECTING' }));
          }
          resolve(res);
        },
        timer,
      });
    });
  }, [postToBridge]);

  const clearSpySelection = useCallback(() => {
    return new Promise<{ success: boolean; error?: string }>((resolve) => {
      const reqId = postToBridge('SPY_CLEAR_SELECTION');
      const timer = window.setTimeout(() => {
        pendingRequestsRef.current.delete(reqId);
        resolve({ success: false, error: 'Clear selection timed out' });
      }, 5_000);

      pendingRequestsRef.current.set(reqId, {
        resolve: (res: any) => {
          setState((prev) => ({
            ...prev,
            spyStatus: 'INSPECTING',
            inspectedElement: null,
            locatorCandidates: [],
            suggestedObjectName: null,
          }));
          resolve(res);
        },
        timer,
      });
    });
  }, [postToBridge]);

  const validateSpyLocator = useCallback((strategy: LocatorStrategy, value: string) => {
    return new Promise<{
      success: boolean;
      matchCount: number;
      isUnique: boolean;
      isValid: boolean;
      errorMessage?: string;
    }>((resolve) => {
      const reqId = postToBridge('SPY_VALIDATE_LOCATOR', { strategy, value });
      const timer = window.setTimeout(() => {
        pendingRequestsRef.current.delete(reqId);
        resolve({
          success: false,
          matchCount: 0,
          isUnique: false,
          isValid: false,
          errorMessage: 'Locator validation timed out',
        });
      }, 5_000);

      pendingRequestsRef.current.set(reqId, {
        resolve: (res: any) => {
          if (res.success && res.data) {
            resolve({
              success: true,
              matchCount: res.data.matchCount ?? 0,
              isUnique: res.data.isUnique ?? (res.data.matchCount === 1),
              isValid: res.data.isValid ?? true,
              errorMessage: res.data.errorMessage,
            });
          } else {
            resolve({
              success: false,
              matchCount: 0,
              isUnique: false,
              isValid: false,
              errorMessage: res.error?.message || res.error || 'Failed to validate locator',
            });
          }
        },
        timer,
      });
    });
  }, [postToBridge]);

  // ==========================================
  // Phase E4: Local Object Staging Operations
  // ==========================================

  const stageObject = useCallback(
    (obj: {
      name: string;
      description?: string;
      category?: string;
      preferredLocator?: LocatorCandidate;
      locators: LocatorCandidate[];
      metadata?: InspectedElementMetadata | null;
    }): StagedTestObject => {
      const newObj: StagedTestObject = {
        id: 'staged_' + Date.now() + '_' + Math.random().toString(36).slice(2, 7),
        projectId: activeProjectId || undefined,
        name: obj.name.trim(),
        description: obj.description?.trim() || undefined,
        category: obj.category?.trim() || undefined,
        preferredLocator: obj.preferredLocator,
        locators: obj.locators,
        metadata: obj.metadata || null,
        stagedAt: new Date().toISOString(),
        status: 'STAGED_LOCAL',
      };

      setState((prev) => {
        const nextList = [newObj, ...prev.stagedObjects];
        persistStaged(nextList);
        return { ...prev, stagedObjects: nextList };
      });

      return newObj;
    },
    [persistStaged]
  );

  const removeStagedObject = useCallback(
    (id: string) => {
      setState((prev) => {
        const nextList = prev.stagedObjects.filter((o) => o.id !== id);
        persistStaged(nextList);
        return { ...prev, stagedObjects: nextList };
      });
    },
    [persistStaged]
  );

  const clearStagedObjects = useCallback(() => {
    setState((prev) => {
      persistStaged([]);
      return { ...prev, stagedObjects: [] };
    });
  }, [persistStaged]);

  const updateStagedObject = useCallback(
    (id: string, updates: Partial<StagedTestObject>) => {
      setState((prev) => {
        const nextList = prev.stagedObjects.map((o) => (o.id === id ? { ...o, ...updates } : o));
        persistStaged(nextList);
        return { ...prev, stagedObjects: nextList };
      });
    },
    [persistStaged]
  );

  // ==========================================
  // Phase E5A: REST Persistence Operations
  // ==========================================

  const persistStagedObject = useCallback(
    async (id: string, targetProjectId?: string): Promise<TestObject> => {
      const projectIdToUse = targetProjectId || activeProjectId;
      if (!projectIdToUse) {
        throw new Error('Cannot persist object: No active project selected.');
      }

      // 1. Locate the staged object in current state
      const targetObj = stagedObjectsRef.current.find((o) => o.id === id);
      if (!targetObj) {
        throw new Error(`Staged object with ID '${id}' not found.`);
      }

      // 2. Prevent concurrent duplicate submissions
      if (savingObjectIdsRef.current.has(id)) {
        throw new Error(`Object '${targetObj.name}' is already being saved.`);
      }

      // 3. Mark object as PERSISTING and track saving ID
      savingObjectIdsRef.current.add(id);
      setState((prev) => {
        const nextList = prev.stagedObjects.map((o) =>
          o.id === id ? { ...o, status: 'PERSISTING' as const, errorMessage: undefined } : o
        );
        persistStaged(nextList, projectIdToUse);
        return {
          ...prev,
          stagedObjects: nextList,
          savingObjectIds: Array.from(savingObjectIdsRef.current),
        };
      });

      try {
        // 4. Map and validate payload
        const payload = mapStagedObjectToCreatePayload(targetObj);

        // 5. Send authenticated request to backend REST API
        const saved = await api.createObject(projectIdToUse, payload);

        // 6. Confirmed success: Remove ONLY this object from staging
        savingObjectIdsRef.current.delete(id);
        setState((prev) => {
          if (projectIdToUse === activeProjectIdRef.current) {
            const nextList = prev.stagedObjects.filter((o) => o.id !== id);
            persistStaged(nextList, projectIdToUse);
            return {
              ...prev,
              stagedObjects: nextList,
              savingObjectIds: Array.from(savingObjectIdsRef.current),
            };
          } else {
            // Project switched while save was in-flight.
            // Reconcile the originating project's storage without contaminating current project state.
            const originList = loadInitialStagedObjects(projectIdToUse).filter((o) => o.id !== id);
            persistStaged(originList, projectIdToUse);
            return {
              ...prev,
              savingObjectIds: Array.from(savingObjectIdsRef.current),
            };
          }
        });

        return saved;
      } catch (err: unknown) {
        // 7. On error: Revert to STAGED_LOCAL, preserve object, record user-friendly error message
        savingObjectIdsRef.current.delete(id);
        let message = 'Failed to persist test object';

        if (err instanceof ObjectMappingError) {
          message = err.message;
        } else if (err instanceof ApiClientError) {
          if (err.status === 400) {
            message = err.apiError?.message || 'Validation failed: Check object name and locator values.';
          } else if (err.status === 401) {
            message = 'Authentication session expired. Please log in again to save.';
          } else if (err.status === 403) {
            message = 'Permission denied: You need OBJECT_WRITE permission to save objects in this project.';
          } else if (err.status === 409) {
            message = err.apiError?.message || `Conflict: An object named '${targetObj.name}' already exists in this project.`;
          } else {
            message = err.apiError?.message || err.message;
          }
        } else if (err instanceof Error) {
          if (err.name === 'TypeError' || err.message.includes('fetch')) {
            message = 'Network error: Unable to reach OpenAutomate server. Please check your connection and retry.';
          } else {
            message = err.message;
          }
        }

        setState((prev) => {
          if (projectIdToUse === activeProjectIdRef.current) {
            const nextList = prev.stagedObjects.map((o) =>
              o.id === id ? { ...o, status: 'STAGED_LOCAL' as const, errorMessage: message } : o
            );
            persistStaged(nextList, projectIdToUse);
            return {
              ...prev,
              stagedObjects: nextList,
              savingObjectIds: Array.from(savingObjectIdsRef.current),
            };
          } else {
            const originList = loadInitialStagedObjects(projectIdToUse).map((o) =>
              o.id === id ? { ...o, status: 'STAGED_LOCAL' as const, errorMessage: message } : o
            );
            persistStaged(originList, projectIdToUse);
            return {
              ...prev,
              savingObjectIds: Array.from(savingObjectIdsRef.current),
            };
          }
        });

        throw new Error(message);
      }
    },
    [activeProjectId, persistStaged]
  );

  const persistAllStagedObjects = useCallback(
    async (targetProjectId?: string): Promise<{
      succeeded: TestObject[];
      failed: { id: string; name: string; error: string }[];
    }> => {
      const projectIdToUse = targetProjectId || activeProjectId;
      if (!projectIdToUse) {
        throw new Error('Cannot persist objects: No active project selected.');
      }

      const listToSave = [...stagedObjectsRef.current];
      const succeeded: TestObject[] = [];
      const failed: { id: string; name: string; error: string }[] = [];

      for (const obj of listToSave) {
        try {
          const saved = await persistStagedObject(obj.id, projectIdToUse);
          succeeded.push(saved);
        } catch (err: any) {
          failed.push({
            id: obj.id,
            name: obj.name,
            error: err.message || 'Failed to save object',
          });
        }
      }

      return { succeeded, failed };
    },
    [activeProjectId, persistStagedObject]
  );

  // Phase E5B: Recorder Operations
  const startRecording = useCallback((targetUrl: string) => {
    return new Promise<{ success: boolean; data?: any; error?: string }>((resolve) => {
      const reqId = postToBridge('RECORDER_START', { targetUrl });
      const timer = window.setTimeout(() => {
        pendingRequestsRef.current.delete(reqId);
        resolve({ success: false, error: 'Recorder start request timed out' });
      }, 20_000);
      pendingRequestsRef.current.set(reqId, {
        resolve: (resp: any) => {
          if (resp?.success && resp?.data) {
            setState((prev) => ({
              ...prev,
              recorderStatus: 'RECORDING',
              activeRecorderSessionId: resp.data.sessionId || null,
              activeRecorderUrl: resp.data.targetUrl || targetUrl,
              recorderSteps: resp.data.steps || [
                {
                  action: 'OPEN_URL',
                  targetUrl: resp.data.targetUrl || targetUrl,
                  timestamp: Date.now(),
                  targetDescription: `Open ${resp.data.targetUrl || targetUrl}`,
                  sequence: 1,
                },
              ],
            }));
          }
          resolve(resp);
        },
        timer,
      });
    });
  }, [postToBridge]);

  const pauseRecording = useCallback(() => {
    return new Promise<{ success: boolean; error?: string }>((resolve) => {
      const reqId = postToBridge('RECORDER_PAUSE');
      const timer = window.setTimeout(() => {
        pendingRequestsRef.current.delete(reqId);
        resolve({ success: false, error: 'Pause timed out' });
      }, 5_000);
      pendingRequestsRef.current.set(reqId, {
        resolve: (resp: any) => {
          if (resp?.success) {
            setState((prev) => ({ ...prev, recorderStatus: 'PAUSED' }));
          }
          resolve(resp);
        },
        timer,
      });
    });
  }, [postToBridge]);

  const resumeRecording = useCallback(() => {
    return new Promise<{ success: boolean; error?: string }>((resolve) => {
      const reqId = postToBridge('RECORDER_RESUME');
      const timer = window.setTimeout(() => {
        pendingRequestsRef.current.delete(reqId);
        resolve({ success: false, error: 'Resume timed out' });
      }, 5_000);
      pendingRequestsRef.current.set(reqId, {
        resolve: (resp: any) => {
          if (resp?.success) {
            setState((prev) => ({ ...prev, recorderStatus: 'RECORDING' }));
          }
          resolve(resp);
        },
        timer,
      });
    });
  }, [postToBridge]);

  const stopRecording = useCallback(() => {
    return new Promise<{ success: boolean; sessionId?: string; error?: string }>((resolve) => {
      const reqId = postToBridge('RECORDER_STOP');
      const timer = window.setTimeout(() => {
        pendingRequestsRef.current.delete(reqId);
        resolve({ success: false, error: 'Stop timed out' });
      }, 5_000);
      pendingRequestsRef.current.set(reqId, {
        resolve: (resp: any) => {
          if (resp?.success) {
            setState((prev) => {
              const incoming = resp?.steps || resp?.data?.steps;
              const nextSteps = Array.isArray(incoming) && incoming.length > 0 ? incoming : prev.recorderSteps;
              return {
                ...prev,
                recorderStatus: 'STOPPED',
                recorderSteps: nextSteps,
              };
            });
          }
          resolve(resp);
        },
        timer,
      });
    });
  }, [postToBridge]);

  const discardRecording = useCallback(() => {
    return new Promise<{ success: boolean; error?: string }>((resolve) => {
      const reqId = postToBridge('RECORDER_DISCARD');
      const timer = window.setTimeout(() => {
        pendingRequestsRef.current.delete(reqId);
        resolve({ success: false, error: 'Discard timed out' });
      }, 5_000);
      pendingRequestsRef.current.set(reqId, {
        resolve: (resp: any) => {
          if (resp?.success) {
            setState((prev) => ({
              ...prev,
              recorderStatus: 'IDLE',
              activeRecorderSessionId: null,
              activeRecorderUrl: null,
              recorderSteps: [],
            }));
          }
          resolve(resp);
        },
        timer,
      });
    });
  }, [postToBridge]);

  const getRecorderState = useCallback(() => {
    return new Promise<{ success: boolean; buffer?: any; error?: string }>((resolve) => {
      const reqId = postToBridge('RECORDER_GET_STATE');
      const timer = window.setTimeout(() => {
        pendingRequestsRef.current.delete(reqId);
        resolve({ success: false, error: 'Get state timed out' });
      }, 5_000);
      pendingRequestsRef.current.set(reqId, {
        resolve: (resp: any) => {
          if (resp?.success && resp?.buffer) {
            setState((prev) => ({
              ...prev,
              recorderStatus: resp.buffer.status || prev.recorderStatus,
              activeRecorderSessionId: resp.buffer.sessionId || prev.activeRecorderSessionId,
              activeRecorderUrl: resp.buffer.targetUrl || prev.activeRecorderUrl,
              recorderSteps: resp.buffer.steps || prev.recorderSteps,
            }));
          }
          resolve(resp);
        },
        timer,
      });
    });
  }, [postToBridge]);

  const clearRecorderBuffer = useCallback(() => {
    postToBridge('RECORDER_DISCARD');
    setState((prev) => ({
      ...prev,
      recorderStatus: 'IDLE',
      activeRecorderSessionId: null,
      activeRecorderUrl: null,
      recorderSteps: [],
    }));
  }, [postToBridge]);

  // Message listener
  useEffect(() => {
    const handleMessage = (event: MessageEvent) => {
      if (event.source !== window || event.origin !== window.location.origin) {
        return;
      }

      const data = event.data;
      if (!data || typeof data !== 'object' || data.source !== 'OPENAUTOMATE_EXTENSION') {
        return;
      }

      const { type, requestId, payload } = data;

      // 1. Extension presence response
      if (type === 'PONG_EXTENSION' || type === 'EXTENSION_READY') {
        if (pingTimeoutTimerRef.current !== null) {
          window.clearTimeout(pingTimeoutTimerRef.current);
          pingTimeoutTimerRef.current = null;
        }
        wasEverDetectedRef.current = true;

        setState((prev) => {
          const isPaired = payload?.status === 'PAIRED' || prev.pairingStatus === 'PAIRED';
          const isPending = prev.pairingStatus === 'PAIRING_PENDING';
          const nextConnectionState: ExtensionConnectionState = isPaired
            ? 'PAIRED'
            : isPending
            ? 'PAIRING_PENDING'
            : 'DETECTED_UNPAIRED';

          return {
            ...prev,
            isExtensionDetected: true,
            connectionState: nextConnectionState,
            extensionVersion: payload?.extensionVersion || prev.extensionVersion || '1.0.0',
            pairingStatus: isPaired ? 'PAIRED' : prev.pairingStatus === 'PAIRED' ? 'PAIRED' : isPending ? 'PAIRING_PENDING' : 'UNPAIRED',
            pairedOrigin: payload?.pairedOrigin || prev.pairedOrigin,
            pairedProjectId: payload?.pairedProjectId || prev.pairedProjectId,
            errorMessage: null,
          };
        });
        return;
      }

      // 2. Pair Success
      if (type === 'PAIR_SUCCESS') {
        if (pingTimeoutTimerRef.current !== null) {
          window.clearTimeout(pingTimeoutTimerRef.current);
          pingTimeoutTimerRef.current = null;
        }
        wasEverDetectedRef.current = true;

        const pending = pendingRequestsRef.current.get(requestId);
        setState((prev) => {
          if (!pending && prev.pairingStatus !== 'PAIRING_PENDING') {
            return prev;
          }
          return {
            ...prev,
            isExtensionDetected: true,
            pairingStatus: 'PAIRED',
            connectionState: 'PAIRED',
            pairedOrigin: payload?.pairedOrigin || window.location.origin,
            pairedProjectId: payload?.pairedProjectId || null,
            isPairingLoading: false,
            errorMessage: null,
          };
        });

        if (pending) {
          clearTimeout(pending.timer);
          pending.resolve({ success: true });
          pendingRequestsRef.current.delete(requestId);
        }
        return;
      }

      // 3. Pair Pending Approval
      if (type === 'PAIR_PENDING_APPROVAL') {
        const pending = pendingRequestsRef.current.get(requestId);
        if (pending) {
          clearTimeout(pending.timer);
          pending.resolve({ success: true, message: 'Approval pending in popup' });
          pendingRequestsRef.current.delete(requestId);
        }

        setState((prev) => ({
          ...prev,
          pairingStatus: 'PAIRING_PENDING',
          connectionState: 'PAIRING_PENDING',
          isPairingLoading: false,
          errorMessage: null,
        }));
        return;
      }

      // 4. Pair Rejected
      if (type === 'PAIR_REJECTED') {
        const pending = pendingRequestsRef.current.get(requestId);
        setState((prev) => {
          if (!pending && prev.pairingStatus !== 'PAIRING_PENDING') {
            return prev;
          }
          return {
            ...prev,
            pairingStatus: 'REJECTED',
            connectionState: 'DETECTED_UNPAIRED',
            isPairingLoading: false,
            errorMessage: 'Pairing request was declined in the extension popup.',
          };
        });

        if (pending) {
          clearTimeout(pending.timer);
          pending.resolve({ success: false, message: 'User rejected pairing' });
          pendingRequestsRef.current.delete(requestId);
        }
        return;
      }

      // 5. Unpair Success
      if (type === 'UNPAIR_SUCCESS') {
        const pending = pendingRequestsRef.current.get(requestId);
        setState((prev) => {
          if (!pending && prev.pairingStatus === 'UNPAIRED') {
            return prev;
          }
          return {
            ...prev,
            pairingStatus: 'UNPAIRED',
            connectionState: 'DETECTED_UNPAIRED',
            pairedOrigin: null,
            pairedProjectId: null,
            isPairingLoading: false,
            errorMessage: null,
          };
        });

        if (pending) {
          clearTimeout(pending.timer);
          pending.resolve({ success: true });
          pendingRequestsRef.current.delete(requestId);
        }
        return;
      }

      // 6. Spy Element Selected (Push Event from Service Worker)
      if (type === 'SPY_ELEMENT_SELECTED') {
        const p = payload as {
          metadata: InspectedElementMetadata;
          candidates: LocatorCandidate[];
          suggestedName?: string;
        };
        const rawCandidates = p?.candidates || [];
        const normalizedCandidates: LocatorCandidate[] = rawCandidates.map(normalizeCandidate);
        setState((prev) => ({
          ...prev,
          spyStatus: 'ELEMENT_SELECTED',
          inspectedElement: p?.metadata || null,
          locatorCandidates: normalizedCandidates,
          suggestedObjectName: p?.suggestedName || null,
        }));
        return;
      }

      // 7. Spy State Update (Push Event from Service Worker)
      if (type === 'SPY_STATE_UPDATE') {
        const p = payload as { status: ExtensionSpyStatus; message?: string; tabId?: number; targetUrl?: string };
        setState((prev) => ({
          ...prev,
          spyStatus: p?.status || prev.spyStatus,
          activeSpyTabId: p?.tabId !== undefined ? p.tabId : prev.activeSpyTabId,
          activeSpyUrl: p?.targetUrl !== undefined ? p.targetUrl : prev.activeSpyUrl,
          ...(p?.status === 'IDLE' || p?.status === 'STOPPED' || p?.status === 'INTERRUPTED'
            ? { inspectedElement: null, locatorCandidates: [], suggestedObjectName: null, activeSpyTabId: null, activeSpyUrl: null }
            : {}),
        }));
        return;
      }

      // 8. Error Response
      if (type === 'ERROR_RESPONSE') {
        const pending = pendingRequestsRef.current.get(requestId);
        if (!pending) {
          return;
        }

        const errorDesc = payload?.message || payload?.code || 'Extension communication error.';
        setState((prev) => ({
          ...prev,
          isPairingLoading: false,
          errorMessage: errorDesc,
        }));

        clearTimeout(pending.timer);
        pending.resolve({ success: false, message: errorDesc, error: errorDesc });
        pendingRequestsRef.current.delete(requestId);
        return;
      }

      // 9. Recorder State Update (Push Event from Service Worker)
      if (type === 'RECORDER_STATE_UPDATE') {
        const p = payload as {
          status?: 'IDLE' | 'RECORDING' | 'PAUSED' | 'STOPPED' | 'ERROR';
          sessionId?: string;
          stepCount?: number;
          step?: any;
          steps?: any[];
          targetUrl?: string;
        };
        setState((prev) => {
          let updatedSteps = prev.recorderSteps;
          if (p?.steps && Array.isArray(p.steps)) {
            updatedSteps = p.steps;
          } else if (p?.step) {
            const existingIdx = prev.recorderSteps.findIndex(
              (s: any) =>
                (p.step.sequence !== undefined && s.sequence === p.step.sequence) ||
                (p.step.id && s.id === p.step.id)
            );
            if (existingIdx >= 0) {
              updatedSteps = [...prev.recorderSteps];
              updatedSteps[existingIdx] = { ...updatedSteps[existingIdx], ...p.step };
            } else {
              updatedSteps = [...prev.recorderSteps, p.step];
            }
          }
          return {
            ...prev,
            recorderStatus: p?.status || prev.recorderStatus,
            activeRecorderSessionId: p?.sessionId !== undefined ? p.sessionId : prev.activeRecorderSessionId,
            activeRecorderUrl: p?.targetUrl !== undefined ? p.targetUrl : prev.activeRecorderUrl,
            recorderSteps: updatedSteps,
          };
        });
        return;
      }

      // 10. Generic Pending Request Resolution (e.g. SPY_START_RESPONSE, RECORDER_START_RESPONSE, etc.)
      const pending = pendingRequestsRef.current.get(requestId);
      if (pending) {
        clearTimeout(pending.timer);
        pendingRequestsRef.current.delete(requestId);
        pending.resolve(payload !== undefined ? payload : data);
      }
    };

    const handleFocus = () => {
      ping();
    };

    window.addEventListener('message', handleMessage);
    window.addEventListener('focus', handleFocus);

    // Initial ping to probe extension
    ping();

    // Gentle heartbeat check every 15 seconds
    const heartbeatInterval = window.setInterval(() => {
      ping();
    }, 15000);

    return () => {
      isMountedRef.current = false;
      if (pingTimeoutTimerRef.current !== null) {
        window.clearTimeout(pingTimeoutTimerRef.current);
        pingTimeoutTimerRef.current = null;
      }
      window.clearInterval(heartbeatInterval);
      window.removeEventListener('message', handleMessage);
      window.removeEventListener('focus', handleFocus);
      // Clean up timers
      pendingRequestsRef.current.forEach(({ timer }) => clearTimeout(timer));
      pendingRequestsRef.current.clear();
    };
  }, [ping]);

  return {
    ...state,
    ping,
    requestPairing,
    unpair,
    cancelPairing,
    // Phase E4: Spy API
    startSpy,
    stopSpy,
    pauseSpy,
    resumeSpy,
    clearSpySelection,
    validateSpyLocator,
    stageObject,
    removeStagedObject,
    clearStagedObjects,
    updateStagedObject,
    // Phase E5A: REST Persistence API
    persistStagedObject,
    persistAllStagedObjects,
    // Phase E5B: Recorder API
    startRecording,
    stopRecording,
    pauseRecording,
    resumeRecording,
    discardRecording,
    getRecorderState,
    clearRecorderBuffer,
  };
}
