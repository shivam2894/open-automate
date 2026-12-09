import { describe, it, expect, vi, afterEach } from 'vitest';
import { getUserFriendlyError, logUserError, isRawTechnicalMessage } from '../utils/errorHandler';
import { ApiClientError } from '../api/client';

describe('errorHandler', () => {
  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('replaces raw network and 5xx technical errors with meaningful messages and logs both', () => {
    const spy = vi.spyOn(console, 'error').mockImplementation(() => {});

    const netMsg = getUserFriendlyError(
      new TypeError('Failed to fetch'),
      'Unable to load projects.',
      'ProjectsListPage.fetchProjects',
    );
    expect(netMsg).toBe('Unable to reach the server. Please check your connection and try again.');
    expect(spy).toHaveBeenCalledWith(
      '[UI Error] Unable to reach the server. Please check your connection and try again.',
      expect.objectContaining({
        userMessage: 'Unable to reach the server. Please check your connection and try again.',
        originalMessage: 'Failed to fetch',
        context: 'ProjectsListPage.fetchProjects',
      }),
    );

    const serverErr = new ApiClientError('java.lang.NullPointerException: Cannot invoke "String.trim()"', 500);
    const serverMsg = getUserFriendlyError(
      serverErr,
      'Unable to save test suite. Please try again.',
      'TestSuiteEditorModal.saveSuite',
    );
    expect(serverMsg).toBe('Unable to save test suite. Please try again.');
    expect(spy).toHaveBeenCalledWith(
      '[UI Error] Unable to save test suite. Please try again.',
      expect.objectContaining({
        userMessage: 'Unable to save test suite. Please try again.',
        originalMessage: 'java.lang.NullPointerException: Cannot invoke "String.trim()"',
        status: 500,
        context: 'TestSuiteEditorModal.saveSuite',
      }),
    );
  });

  it('never leaks HTML proxy errors or JS runtime errors to the UI', () => {
    vi.spyOn(console, 'error').mockImplementation(() => {});

    const htmlMsg = getUserFriendlyError(
      new ApiClientError('<html><head><title>502 Bad Gateway</title></head></html>', 502),
      'Service is temporarily unavailable.',
    );
    expect(htmlMsg).toBe('Service is temporarily unavailable.');

    const jsMsg = getUserFriendlyError(
      new TypeError("Cannot read properties of undefined (reading 'id')"),
      'Something went wrong while loading details.',
    );
    expect(jsMsg).toBe('Something went wrong while loading details.');

    expect(isRawTechnicalMessage('Request failed with status 500')).toBe(true);
    expect(isRawTechnicalMessage('Dataset exceeds maximum allowed rows of 500')).toBe(false);
  });

  it('preserves clean domain validation messages on 4xx while logging original error', () => {
    const spy = vi.spyOn(console, 'error').mockImplementation(() => {});

    const apiErr = new ApiClientError('Dataset exceeds maximum allowed rows of 500', 400, {
      status: 400,
      error: 'Bad Request',
      message: 'Dataset exceeds maximum allowed rows of 500',
      timestamp: '2026-12-09T00:00:00Z',
    });

    const msg = getUserFriendlyError(apiErr, 'Unable to upload dataset.', 'DataManager.upload');
    expect(msg).toBe('Dataset exceeds maximum allowed rows of 500');
    expect(spy).toHaveBeenCalledWith(
      '[UI Error] Dataset exceeds maximum allowed rows of 500',
      expect.objectContaining({
        userMessage: 'Dataset exceeds maximum allowed rows of 500',
        originalMessage: 'Dataset exceeds maximum allowed rows of 500',
        status: 400,
      }),
    );
  });

  it('maps 401, 403, 413, and 429 to clear user-facing messages', () => {
    vi.spyOn(console, 'error').mockImplementation(() => {});

    expect(getUserFriendlyError(new ApiClientError('Unauthorized', 401), 'Fallback')).toBe(
      'Your session has expired. Please sign in again.',
    );
    expect(getUserFriendlyError(new ApiClientError('Forbidden', 403), 'Fallback')).toBe(
      'You do not have permission to perform this action.',
    );
    expect(getUserFriendlyError(new ApiClientError('Payload Too Large', 413), 'Fallback')).toBe(
      'The uploaded file is too large. Please choose a smaller file.',
    );
    expect(getUserFriendlyError(new ApiClientError('Too Many Requests', 429), 'Fallback')).toBe(
      'Too many requests right now. Please wait a moment and try again.',
    );
  });

  it('logUserError logs custom user-facing message alongside raw error', () => {
    const spy = vi.spyOn(console, 'error').mockImplementation(() => {});
    const res = logUserError(
      'Invalid regular expression pattern.',
      new SyntaxError('Unterminated group'),
      'ObjectModal.validateRegex',
    );
    expect(res).toBe('Invalid regular expression pattern.');
    expect(spy).toHaveBeenCalledWith(
      '[UI Error] Invalid regular expression pattern.',
      expect.objectContaining({
        userMessage: 'Invalid regular expression pattern.',
        originalMessage: 'Unterminated group',
        context: 'ObjectModal.validateRegex',
      }),
    );
  });
});
