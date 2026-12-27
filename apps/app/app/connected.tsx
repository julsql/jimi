import { useEffect, useState } from 'react';
import { View, Text, StyleSheet, Platform } from 'react-native';
import { Link, useLocalSearchParams, useRouter } from 'expo-router';
import { colors, spacing, typography } from '../theme/styles';
import { completeConnect } from '../api/calendarConnection';
import { useUserId } from '../hooks/useUserId';

// Landing page of the OAuth return (web popup, or native deep link). The link is
// only made once this install confirms it with its own user id and key, so a
// connection URL sent by someone else cannot attach your calendar to them.
export default function Connected() {
  const { pending } = useLocalSearchParams<{ pending?: string }>();
  const userId = useUserId();
  const router = useRouter();
  const [connected, setConnected] = useState<boolean | null>(null);

  useEffect(() => {
    if (!pending) {
      setConnected(false);
      return;
    }
    if (!userId) return;
    let cancelled = false;
    completeConnect(userId, pending).then((ok) => {
      if (cancelled) return;
      setConnected(ok);
      if (!ok) return;
      // Web: close the popup, the chat then sees the calendar as connected.
      // Native: Android opens this screen over the chat, so go back to it.
      if (Platform.OS === 'web') window.close();
      else router.dismissTo('/home');
    });
    return () => {
      cancelled = true;
    };
  }, [pending, userId, router]);

  return (
    <View style={styles.container}>
      <Text style={styles.title}>
        {connected === null
          ? 'Connecting your calendar…'
          : connected
            ? 'Calendar connected ✅'
            : 'Calendar not connected'}
      </Text>
      <Text style={styles.subtitle}>
        {connected === false
          ? 'Start the connection again from Jimi.'
          : 'You can close this tab and return to Jimi.'}
      </Text>
      <Link href="/home" dismissTo style={styles.subtitle}>
        Back to Jimi
      </Link>
    </View>
  );
}

const styles = StyleSheet.create({
  container: {
    flex: 1,
    alignItems: 'center',
    justifyContent: 'center',
    padding: spacing.lg,
    backgroundColor: colors.background,
  },
  title: {
    fontFamily: typography.brandFamily,
    fontSize: typography.title,
    fontWeight: '600',
    color: colors.text,
    marginBottom: spacing.sm,
  },
  subtitle: {
    fontFamily: typography.bodyFamily,
    fontSize: typography.body,
    color: colors.textMuted,
    textAlign: 'center',
  },
});
