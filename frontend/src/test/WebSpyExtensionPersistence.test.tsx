/**
 * OpenAutomate Frontend — Object Spy Extension Persistence Tests (Phase E5A)
 *
 * Verifies:
 * - Successful save removes only the saved object from staging and calls onObjectSaved
 * - Normalization of TEST_ID strategy to bare token on outgoing API payload
 * - 400 Validation, 401 Auth, 403 Forbidden, 409 Conflict, and Network failures preserve staged objects
 * - Rapid repeated clicks dispatch at most one request (double-submit prevention)
 * - Save All Staged handles multiple objects sequentially and preserves failed objects
 * - Project isolation during in-flight requests prevents cross-project contamination
 * - Inline editing of staged object name and category enables recovery from conflicts
 */

import { act, renderHook } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { api, ApiClientError } from '../api/client';
import { useExtensionBridge } from '../hooks/useExtensionBridge';
import type { LocatorCandidate, StagedTestObject, TestObject } from '../types';

describe('Phase E5A: Web Spy Extension Persistence & Lifecycle Suite', () => {
  const mockProjectId = 'proj_test_alpha';

  const mockCandidate: LocatorCandidate = {
    strategy: 'TEST_ID',
    value: '[data-qa="checkout-btn"]',
    exact: false,
    priority: 1,
    enabled: true,
    matchCount: 1,
    unique: true,
    valid: true,
  };

  const sampleStagedObject: StagedTestObject = {
    id: 'staged_item_1',
    projectId: mockProjectId,
    name: 'Checkout_Button',
    description: 'Main checkout button',
    category: 'Cart',
    preferredLocator: mockCandidate,
    locators: [
      mockCandidate,
      {
        strategy: 'CSS',
        value: 'button.checkout-btn',
        exact: true,
        priority: 2,
        enabled: true,
        matchCount: 1,
        unique: true,
        valid: true,
      },
    ],
    stagedAt: new Date().toISOString(),
    status: 'STAGED_LOCAL',
  };

  beforeEach(() => {
    sessionStorage.clear();
    vi.restoreAllMocks();
  });

  afterEach(() => {
    sessionStorage.clear();
    vi.restoreAllMocks();
  });

  it('successfully persists a staged object, removes ONLY that object, and normalizes TEST_ID', async () => {
    const secondObject: StagedTestObject = {
      ...sampleStagedObject,
      id: 'staged_item_2',
      name: 'Secondary_Button',
    };

    // Pre-seed 2 staged objects
    sessionStorage.setItem(
      `openautomate_staged_objects_${mockProjectId}`,
      JSON.stringify([sampleStagedObject, secondObject])
    );

    const mockSavedResponse: TestObject = {
      schemaVersion: '1.0',
      id: 'obj_persisted_123',
      name: 'Checkout_Button',
      description: 'Main checkout button',
      category: 'Cart',
      locators: [
        { strategy: 'TEST_ID', value: 'checkout-btn', priority: 1, enabled: true, exact: false },
        { strategy: 'CSS', value: 'button.checkout-btn', priority: 2, enabled: true, exact: true },
      ],
      createdAt: new Date().toISOString(),
      updatedAt: new Date().toISOString(),
    };

    const createObjectSpy = vi.spyOn(api, 'createObject').mockResolvedValue(mockSavedResponse);

    const { result } = renderHook(() => useExtensionBridge(mockProjectId, 'Alpha Project'));

    expect(result.current.stagedObjects).toHaveLength(2);

    let savedResult: TestObject | undefined;
    await act(async () => {
      savedResult = await result.current.persistStagedObject('staged_item_1');
    });

    // 1. Verify API was called with normalized payload
    expect(createObjectSpy).toHaveBeenCalledTimes(1);
    expect(createObjectSpy).toHaveBeenCalledWith(
      mockProjectId,
      expect.objectContaining({
        name: 'Checkout_Button',
        description: 'Main checkout button',
        category: 'Cart',
        locators: [
          expect.objectContaining({
            strategy: 'TEST_ID',
            value: 'checkout-btn', // normalized from [data-qa="checkout-btn"]
            priority: 1,
          }),
          expect.objectContaining({
            strategy: 'CSS',
            value: 'button.checkout-btn',
            priority: 2,
          }),
        ],
      })
    );

    expect(savedResult).toEqual(mockSavedResponse);

    // 2. Verify ONLY the saved object was removed; secondObject remains
    expect(result.current.stagedObjects).toHaveLength(1);
    expect(result.current.stagedObjects[0].id).toBe('staged_item_2');

    // 3. Verify sessionStorage updated accordingly
    const stored = JSON.parse(
      sessionStorage.getItem(`openautomate_staged_objects_${mockProjectId}`) || '[]'
    );
    expect(stored).toHaveLength(1);
    expect(stored[0].id).toBe('staged_item_2');
  });

  it('preserves staged object and sets descriptive error on 400 Validation failure', async () => {
    sessionStorage.setItem(
      `openautomate_staged_objects_${mockProjectId}`,
      JSON.stringify([sampleStagedObject])
    );

    const badRequestError = new ApiClientError('Validation error', 400, {
      status: 400,
      error: 'Bad Request',
      message: 'Object name contains invalid characters',
      timestamp: new Date().toISOString(),
    });

    vi.spyOn(api, 'createObject').mockRejectedValue(badRequestError);

    const { result } = renderHook(() => useExtensionBridge(mockProjectId));

    await act(async () => {
      await expect(result.current.persistStagedObject('staged_item_1')).rejects.toThrow(
        'Object name contains invalid characters'
      );
    });

    // Object remains in staged list
    expect(result.current.stagedObjects).toHaveLength(1);
    expect(result.current.stagedObjects[0].id).toBe('staged_item_1');
    expect(result.current.stagedObjects[0].status).toBe('STAGED_LOCAL');
    expect(result.current.stagedObjects[0].errorMessage).toBe(
      'Object name contains invalid characters'
    );
  });

  it('preserves staged object and guides re-authentication on 401 Session Expired', async () => {
    sessionStorage.setItem(
      `openautomate_staged_objects_${mockProjectId}`,
      JSON.stringify([sampleStagedObject])
    );

    const unauthorizedError = new ApiClientError('Unauthorized', 401);
    vi.spyOn(api, 'createObject').mockRejectedValue(unauthorizedError);

    const { result } = renderHook(() => useExtensionBridge(mockProjectId));

    await act(async () => {
      await expect(result.current.persistStagedObject('staged_item_1')).rejects.toThrow(
        'Authentication session expired'
      );
    });

    expect(result.current.stagedObjects).toHaveLength(1);
    expect(result.current.stagedObjects[0].errorMessage).toContain(
      'Authentication session expired. Please log in again to save.'
    );
  });

  it('preserves staged object and explains OBJECT_WRITE requirement on 403 Forbidden', async () => {
    sessionStorage.setItem(
      `openautomate_staged_objects_${mockProjectId}`,
      JSON.stringify([sampleStagedObject])
    );

    const forbiddenError = new ApiClientError('Forbidden', 403);
    vi.spyOn(api, 'createObject').mockRejectedValue(forbiddenError);

    const { result } = renderHook(() => useExtensionBridge(mockProjectId));

    await act(async () => {
      await expect(result.current.persistStagedObject('staged_item_1')).rejects.toThrow(
        'Permission denied: You need OBJECT_WRITE permission'
      );
    });

    expect(result.current.stagedObjects).toHaveLength(1);
    expect(result.current.stagedObjects[0].errorMessage).toContain('OBJECT_WRITE');
  });

  it('preserves staged object and facilitates recovery on 409 Duplicate Name Conflict', async () => {
    sessionStorage.setItem(
      `openautomate_staged_objects_${mockProjectId}`,
      JSON.stringify([sampleStagedObject])
    );

    const conflictError = new ApiClientError('Conflict', 409, {
      status: 409,
      error: 'Conflict',
      message: "An object named 'Checkout_Button' already exists in this project",
      timestamp: new Date().toISOString(),
    });
    vi.spyOn(api, 'createObject').mockRejectedValue(conflictError);

    const { result } = renderHook(() => useExtensionBridge(mockProjectId));

    await act(async () => {
      await expect(result.current.persistStagedObject('staged_item_1')).rejects.toThrow(
        "An object named 'Checkout_Button' already exists in this project"
      );
    });

    expect(result.current.stagedObjects).toHaveLength(1);
    expect(result.current.stagedObjects[0].errorMessage).toContain('already exists in this project');

    // Simulate user editing the object name to Checkout_Button_v2 and retrying
    act(() => {
      result.current.updateStagedObject('staged_item_1', {
        name: 'Checkout_Button_v2',
        errorMessage: undefined,
      });
    });

    expect(result.current.stagedObjects[0].name).toBe('Checkout_Button_v2');
    expect(result.current.stagedObjects[0].errorMessage).toBeUndefined();

    // Now mock success for renamed object
    vi.spyOn(api, 'createObject').mockResolvedValue({
      schemaVersion: '1.0',
      id: 'obj_v2',
      name: 'Checkout_Button_v2',
      description: null,
      category: null,
      locators: [],
      createdAt: new Date().toISOString(),
      updatedAt: new Date().toISOString(),
    });

    await act(async () => {
      await result.current.persistStagedObject('staged_item_1');
    });

    // Successfully saved object is now removed
    expect(result.current.stagedObjects).toHaveLength(0);
  });

  it('preserves staged object on network failure without claiming confirmed failure or success', async () => {
    sessionStorage.setItem(
      `openautomate_staged_objects_${mockProjectId}`,
      JSON.stringify([sampleStagedObject])
    );

    vi.spyOn(api, 'createObject').mockRejectedValue(new TypeError('Failed to fetch'));

    const { result } = renderHook(() => useExtensionBridge(mockProjectId));

    await act(async () => {
      await expect(result.current.persistStagedObject('staged_item_1')).rejects.toThrow(
        'Network error: Unable to reach OpenAutomate server'
      );
    });

    expect(result.current.stagedObjects).toHaveLength(1);
    expect(result.current.stagedObjects[0].errorMessage).toContain('Network error');
  });

  it('prevents rapid double-submit on the same staged object', async () => {
    sessionStorage.setItem(
      `openautomate_staged_objects_${mockProjectId}`,
      JSON.stringify([sampleStagedObject])
    );

    let resolvePromise: (val: any) => void;
    const delayedPromise = new Promise((resolve) => {
      resolvePromise = resolve;
    });

    const createSpy = vi.spyOn(api, 'createObject').mockReturnValue(delayedPromise as any);

    const { result } = renderHook(() => useExtensionBridge(mockProjectId));

    // First call begins in-flight
    let firstCallPromise: Promise<TestObject>;
    act(() => {
      firstCallPromise = result.current.persistStagedObject('staged_item_1');
    });

    // Immediate second call while first is in-flight
    await act(async () => {
      await expect(result.current.persistStagedObject('staged_item_1')).rejects.toThrow(
        "is already being saved"
      );
    });

    // Resolve first call
    await act(async () => {
      resolvePromise!({
        id: 'obj_1',
        name: 'Checkout_Button',
        locators: [],
      });
      await firstCallPromise;
    });

    // Ensure createObject was invoked only once
    expect(createSpy).toHaveBeenCalledTimes(1);
    expect(result.current.stagedObjects).toHaveLength(0);
  });

  it('executes persistAllStagedObjects sequentially, removing succeeded and preserving failed', async () => {
    const obj1 = { ...sampleStagedObject, id: 'staged_batch_1', name: 'Button_1' };
    const obj2 = { ...sampleStagedObject, id: 'staged_batch_2', name: 'Button_2' };
    const obj3 = { ...sampleStagedObject, id: 'staged_batch_3', name: 'Button_3' };

    sessionStorage.setItem(
      `openautomate_staged_objects_${mockProjectId}`,
      JSON.stringify([obj1, obj2, obj3])
    );

    // Mock: Button_1 succeeds, Button_2 fails with 409, Button_3 succeeds
    vi.spyOn(api, 'createObject').mockImplementation(async (_pid, payload) => {
      if (payload.name === 'Button_2') {
        throw new ApiClientError('Conflict', 409, {
          status: 409,
          error: 'Conflict',
          message: "An object named 'Button_2' already exists",
          timestamp: new Date().toISOString(),
        });
      }
      return {
        id: `saved_${payload.name}`,
        name: payload.name,
        locators: [],
      } as any;
    });

    const { result } = renderHook(() => useExtensionBridge(mockProjectId));

    let batchResult: { succeeded: TestObject[]; failed: { id: string; error: string }[] } | undefined;
    await act(async () => {
      batchResult = await result.current.persistAllStagedObjects();
    });

    expect(batchResult?.succeeded).toHaveLength(2);
    expect(batchResult?.failed).toHaveLength(1);
    expect(batchResult?.failed[0].id).toBe('staged_batch_2');

    // Only Button_2 remains in staged objects
    expect(result.current.stagedObjects).toHaveLength(1);
    expect(result.current.stagedObjects[0].id).toBe('staged_batch_2');
    expect(result.current.stagedObjects[0].errorMessage).toContain('already exists');
  });

  it('enforces project isolation: in-flight save does not contaminate a newly switched project in SPA', async () => {
    const projectAlpha = 'proj_alpha';
    const projectBeta = 'proj_beta';

    const objAlpha: StagedTestObject = {
      ...sampleStagedObject,
      id: 'staged_alpha',
      projectId: projectAlpha,
      name: 'Alpha_Btn',
    };
    const objBeta: StagedTestObject = {
      ...sampleStagedObject,
      id: 'staged_beta',
      projectId: projectBeta,
      name: 'Beta_Btn',
    };

    sessionStorage.setItem(
      `openautomate_staged_objects_${projectAlpha}`,
      JSON.stringify([objAlpha])
    );
    sessionStorage.setItem(
      `openautomate_staged_objects_${projectBeta}`,
      JSON.stringify([objBeta])
    );

    let resolveAlpha: (val: any) => void;
    vi.spyOn(api, 'createObject').mockReturnValue(
      new Promise((res) => {
        resolveAlpha = res;
      }) as any
    );

    const { result, rerender } = renderHook(
      ({ pid }) => useExtensionBridge(pid),
      { initialProps: { pid: projectAlpha } }
    );

    expect(result.current.stagedObjects).toHaveLength(1);
    expect(result.current.stagedObjects[0].name).toBe('Alpha_Btn');

    // Start save on Alpha
    let alphaSavePromise: Promise<TestObject>;
    act(() => {
      alphaSavePromise = result.current.persistStagedObject('staged_alpha', projectAlpha);
    });

    // User switches project in React SPA to projectBeta while Alpha save is in flight
    rerender({ pid: projectBeta });

    // Current hook state reflects Beta
    expect(result.current.stagedObjects).toHaveLength(1);
    expect(result.current.stagedObjects[0].name).toBe('Beta_Btn');

    // Resolve Alpha save
    await act(async () => {
      resolveAlpha!({ id: 'persisted_alpha', name: 'Alpha_Btn', locators: [] });
      await alphaSavePromise;
    });

    // Beta's staging list is untouched
    expect(result.current.stagedObjects).toHaveLength(1);
    expect(result.current.stagedObjects[0].name).toBe('Beta_Btn');

    // Alpha's sessionStorage storage is cleanly cleared
    const alphaStored = JSON.parse(
      sessionStorage.getItem(`openautomate_staged_objects_${projectAlpha}`) || '[]'
    );
    expect(alphaStored).toHaveLength(0);

    // Beta's sessionStorage storage is intact
    const betaStored = JSON.parse(
      sessionStorage.getItem(`openautomate_staged_objects_${projectBeta}`) || '[]'
    );
    expect(betaStored).toHaveLength(1);
    expect(betaStored[0].name).toBe('Beta_Btn');
  });
});

