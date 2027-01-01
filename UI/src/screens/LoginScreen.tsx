import { useState } from 'react';
import { Image, KeyboardAvoidingView, ScrollView, StyleSheet, Text, View } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { useAuth } from '../auth/AuthContext';
import { Button, Field } from '../components/ui';
import { accountErrorMessage } from '../lib/account/messages';
import { colors, spacing, type } from '../theme';

const logo = require('../../assets/icon.png');

type LoginValues = { email: string; password: string };

const EMPTY_VALUES: LoginValues = { email: '', password: '' };

export default function LoginScreen() {
  const { login } = useAuth();
  const [values, setValues] = useState(EMPTY_VALUES);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const { email, password } = values;
  const canLogin = email.trim().length > 0 && password.length > 0 && !loading;

  function update(change: Partial<LoginValues>) {
    setValues((current) => ({ ...current, ...change }));
  }

  async function onLogin() {
    setLoading(true);
    setError(null);
    try {
      await login(email.trim(), password);
    } catch (err) {
      setError(accountErrorMessage(err));
    } finally {
      setLoading(false);
    }
  }

  return (
    // Outermost, as in Screen: it measures from the top of the window.
    <KeyboardAvoidingView style={styles.root} behavior="padding">
      <SafeAreaView style={styles.root}>
        <ScrollView contentContainerStyle={styles.content} keyboardShouldPersistTaps="handled">
          <Image source={logo} style={styles.logo} accessibilityIgnoresInvertColors />
          <Text accessibilityRole="header" style={styles.title}>
            FC Växjö
          </Text>
          <View style={styles.form}>
            <Field
              label="E-post"
              autoCapitalize="none"
              autoComplete="email"
              keyboardType="email-address"
              value={email}
              onChangeText={(email) => update({ email })}
            />
            <Field
              label="Lösenord"
              secureTextEntry
              autoCapitalize="none"
              autoComplete="password"
              value={password}
              onChangeText={(password) => update({ password })}
            />
            {error ? <Text style={styles.error}>{error}</Text> : null}
            <Button title="Logga in" onPress={onLogin} disabled={!canLogin} block />
          </View>
        </ScrollView>
      </SafeAreaView>
    </KeyboardAvoidingView>
  );
}

const styles = StyleSheet.create({
  root: { flex: 1, backgroundColor: colors.background },
  content: { flexGrow: 1, justifyContent: 'center', padding: spacing.page },
  logo: { width: 112, height: 112, alignSelf: 'center' },
  title: {
    ...type.screenTitle,
    fontSize: 28,
    lineHeight: 34,
    letterSpacing: 28 * 0.02,
    textAlign: 'center',
    marginTop: spacing.md,
    marginBottom: spacing.lg,
  },
  form: { gap: spacing.md },
  error: { ...type.body, color: colors.warning },
});
