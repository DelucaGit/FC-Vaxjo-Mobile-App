import { useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { useAuth } from '../../auth/AuthContext';
import { Button, Field, useToast } from '../ui';
import { accountErrorMessage, PASSWORDS_DIFFER_MESSAGE } from '../../lib/account/messages';
import { colors, spacing, type } from '../../theme';

type Props = {
  /** Runs after the API has accepted the new password. */
  onSaved?: () => void;
};

type PasswordValues = { current: string; next: string; confirm: string };

const EMPTY_VALUES: PasswordValues = { current: '', next: '', confirm: '' };

export function ChangePasswordForm({ onSaved }: Props) {
  const toast = useToast();
  const { changePassword } = useAuth();
  const [values, setValues] = useState(EMPTY_VALUES);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const { current, next, confirm } = values;
  const differ = next.length > 0 && confirm.length > 0 && next !== confirm;
  const canSave = current.length > 0 && next.length > 0 && next === confirm && !saving;

  function update(change: Partial<PasswordValues>) {
    setValues((current) => ({ ...current, ...change }));
  }

  async function onSave() {
    setSaving(true);
    setError(null);
    try {
      await changePassword(current, next);
      toast.show('Lösenordet är bytt');
      onSaved?.();
    } catch (err) {
      setError(accountErrorMessage(err));
    } finally {
      setSaving(false);
    }
  }

  return (
    <View style={styles.form}>
      <Field
        label="Nuvarande lösenord"
        secureTextEntry
        autoCapitalize="none"
        value={current}
        onChangeText={(current) => update({ current })}
      />
      <Field
        label="Nytt lösenord"
        secureTextEntry
        autoCapitalize="none"
        value={next}
        onChangeText={(next) => update({ next })}
      />
      <Field
        label="Bekräfta"
        secureTextEntry
        autoCapitalize="none"
        value={confirm}
        onChangeText={(confirm) => update({ confirm })}
      />
      {differ ? <Text style={styles.warning}>{PASSWORDS_DIFFER_MESSAGE}</Text> : null}
      {error ? <Text style={styles.warning}>{error}</Text> : null}
      <Button title="Spara" onPress={onSave} disabled={!canSave} block />
    </View>
  );
}

const styles = StyleSheet.create({
  form: { gap: spacing.md },
  warning: { ...type.body, color: colors.warning },
});
