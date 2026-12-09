import { StyleSheet, Text } from 'react-native';
import { colors, spacing, type } from '../../theme';

export function ErrorText({ message }: { message: string | null }) {
  if (!message) {
    return null;
  }
  return (
    <Text accessibilityRole="alert" style={[type.body, styles.error]}>
      {message}
    </Text>
  );
}

const styles = StyleSheet.create({
  error: { color: colors.warning, paddingHorizontal: spacing.page, paddingVertical: spacing.md },
});
