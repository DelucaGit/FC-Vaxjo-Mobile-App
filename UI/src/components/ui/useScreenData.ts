import {
  useCallback,
  useEffect,
  useRef,
  useState,
  type Dispatch,
  type SetStateAction,
} from 'react';
import { useFocusEffect } from '@react-navigation/native';
import { useRefresh, type RefreshState } from './useRefresh';

/** The one text we show when an error has no message of its own. */
export const FALLBACK_ERROR = 'Något gick fel';

/**
 * The API modules throw an Error whose message is already Swedish
 * (the server's "message", or the friendly 403 from `readErrorMessage`).
 */
export function errorMessage(error: unknown): string {
  return error instanceof Error ? error.message : FALLBACK_ERROR;
}

export type ScreenData<T> = {
  /** null until the first load has answered. A failed reload keeps the old data. */
  data: T | null;
  /** The error text to show, or null. Cleared by the next load that works. */
  error: string | null;
  /** True until the first load has answered (with data or an error). */
  loading: boolean;
  /** Pass to `<Screen refresh={...}>` for pull-to-refresh. */
  refresh: RefreshState;
  /** Load again without the spinner, e.g. after the user changed something. */
  reload: () => Promise<void>;
  /** Change the shown data by hand, e.g. drop a row the user just removed. */
  setData: Dispatch<SetStateAction<T | null>>;
};

/** A load function, or null while the screen is not ready to load yet. */
export type ScreenLoad<T> = (() => Promise<T>) | null;

/**
 * Shared core. `run` loads once and drops the answer when `isActive()` has
 * turned false, so a slow answer cannot overwrite a newer screen state.
 */
function useLoader<T>(load: ScreenLoad<T>) {
  const [data, setData] = useState<T | null>(null);
  const [error, setError] = useState<string | null>(null);
  const mounted = useRef(true);

  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
    };
  }, []);

  // Written with .then (not async/await) so the lint rule can see that setState runs later.
  const run = useCallback(
    (isActive: () => boolean): Promise<void> => {
      if (!load) {
        return Promise.resolve();
      }
      return load().then(
        (value) => {
          if (!isActive()) return;
          setData(value);
          setError(null);
        },
        (e: unknown) => {
          if (isActive()) setError(errorMessage(e));
        },
      );
    },
    [load],
  );

  const reload = useCallback(() => run(() => mounted.current), [run]);
  const refresh = useRefresh(reload);

  const result: ScreenData<T> = {
    data,
    error,
    loading: data === null && error === null,
    refresh,
    reload,
    setData,
  };
  return { run, result };
}

/**
 * Loads a screen's data each time the screen gets focus (and again when `load`
 * changes). An answer that arrives after the screen lost focus is ignored.
 *
 * `load` must be stable between renders: wrap it in useCallback.
 */
export function useScreenData<T>(load: ScreenLoad<T>): ScreenData<T> {
  const { run, result } = useLoader(load);
  useFocusEffect(
    useCallback(() => {
      let active = true;
      void run(() => active);
      return () => {
        active = false;
      };
    }, [run]),
  );
  return result;
}

/**
 * Same as useScreenData, but loads when the screen mounts and when `load`
 * changes, not on focus. For screens that are not a navigation screen of their
 * own, or that must not reload when the user comes back.
 */
export function useScreenDataOnMount<T>(load: ScreenLoad<T>): ScreenData<T> {
  const { run, result } = useLoader(load);
  useEffect(() => {
    let active = true;
    void run(() => active);
    return () => {
      active = false;
    };
  }, [run]);
  return result;
}
