import { act, renderHook } from '@testing-library/react-native';
import { deferred } from '../test/deferred';
import { FALLBACK_ERROR } from '../lib/errorMessage';
import { useScreenData, useScreenDataOnMount } from './useScreenData';

/**
 * A stand-in for the navigator: the focus effect runs on `focus()` and its
 * cleanup on `blur()`, the way React Navigation does when the user switches screens.
 */
let focusEffect: (() => void | (() => void)) | null = null;
let blurCleanup: void | (() => void);
jest.mock('@react-navigation/native', () => ({
  useFocusEffect: (effect: () => void | (() => void)) => {
    focusEffect = effect;
  },
}));
async function focus() {
  await act(async () => {
    blurCleanup = focusEffect?.();
  });
}
async function blur() {
  await act(async () => {
    if (blurCleanup) blurCleanup();
    blurCleanup = undefined;
  });
}

beforeEach(() => {
  focusEffect = null;
  blurCleanup = undefined;
});

describe('useScreenData (focus)', () => {
  test('loads when the screen gets focus and loads again on the next focus', async () => {
    const load = jest.fn().mockResolvedValueOnce('first').mockResolvedValueOnce('second');
    const { result } = await renderHook(() => useScreenData(load));
    expect(load).not.toHaveBeenCalled();
    expect(result.current.loading).toBe(true);

    await focus();
    await act(async () => {});
    expect(result.current.data).toBe('first');
    expect(result.current.loading).toBe(false);

    await blur();
    await focus();
    await act(async () => {});
    expect(result.current.data).toBe('second');
  });

  test('an answer that arrives after the screen lost focus is ignored', async () => {
    const call = deferred<string>();
    const load = jest.fn(() => call.promise);
    const { result } = await renderHook(() => useScreenData(load));

    await focus();
    await blur();
    await call.resolve('late');

    expect(result.current.data).toBeNull();
  });
});

describe('useScreenDataOnMount', () => {
  test('an answer that arrives after unmount is ignored', async () => {
    const call = deferred<string>();
    const errors = jest.spyOn(console, 'error').mockImplementation(() => undefined);
    const { result, unmount } = await renderHook(() => useScreenDataOnMount(() => call.promise));

    await act(async () => unmount());
    await call.resolve('late');

    expect(result.current.data).toBeNull();
    expect(errors).not.toHaveBeenCalled();
    errors.mockRestore();
  });

  test('a failed load shows the error message, and the next load that works clears it', async () => {
    const load = jest
      .fn()
      .mockRejectedValueOnce(new Error('Laget finns inte'))
      .mockResolvedValueOnce(['ok']);
    const { result } = await renderHook(() => useScreenDataOnMount(load));
    await act(async () => {});

    expect(result.current.error).toBe('Laget finns inte');
    expect(result.current.loading).toBe(false);

    await act(async () => result.current.reload());
    expect(result.current.error).toBeNull();
    expect(result.current.data).toEqual(['ok']);
  });

  test('something that is not an Error gets the one fallback text', async () => {
    const { result } = await renderHook(() =>
      useScreenDataOnMount(() => Promise.reject('boom')),
    );
    await act(async () => {});

    expect(result.current.error).toBe(FALLBACK_ERROR);
  });

  test('refresh loads again and the spinner stops when the answer is in', async () => {
    const call = deferred<string>();
    const load = jest.fn().mockResolvedValueOnce('first').mockReturnValueOnce(call.promise);
    const { result } = await renderHook(() => useScreenDataOnMount(load));
    await act(async () => {});
    expect(result.current.data).toBe('first');

    await act(async () => result.current.refresh.onRefresh());
    expect(result.current.refresh.refreshing).toBe(true);

    await call.resolve('second');
    expect(result.current.refresh.refreshing).toBe(false);
    expect(result.current.data).toBe('second');
    expect(load).toHaveBeenCalledTimes(2);
  });

  test('a null load waits and loads once a load function is given', async () => {
    const load = jest.fn().mockResolvedValue('ready');
    const { result, rerender } = await renderHook(
      ({ fn }: { fn: (() => Promise<string>) | null }) => useScreenDataOnMount(fn),
      { initialProps: { fn: null as (() => Promise<string>) | null } },
    );
    await act(async () => {});
    expect(result.current.loading).toBe(true);

    await rerender({ fn: load });
    await act(async () => {});
    expect(result.current.data).toBe('ready');
  });
});
