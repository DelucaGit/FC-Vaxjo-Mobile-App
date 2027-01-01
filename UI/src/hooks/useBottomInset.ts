import { useContext } from 'react';
import { SafeAreaInsetsContext } from 'react-native-safe-area-context';

/**
 * The height of the phone's own buttons or gesture bar at the bottom of the screen.
 * For things that are drawn over the whole window (dialogs, the toast); a page gets it from `Screen`.
 *
 * Reads the context directly: it is null in tests without a SafeAreaProvider, instead of throwing.
 */
export function useBottomInset(): number {
  return useContext(SafeAreaInsetsContext)?.bottom ?? 0;
}
