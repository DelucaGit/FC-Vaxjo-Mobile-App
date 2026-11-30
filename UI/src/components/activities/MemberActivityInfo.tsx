import { StyleSheet, View } from 'react-native';
import type { LeaveRequest } from '../../api/leaveRequests';
import { canRequestLeave } from '../../lib/leave/leaveForActivity';
import type { Aktivitet } from '../../lib/activities/aktivitet';
import { spacing } from '../../theme';
import { LeaveAction } from '../home';

export type MemberDetail = {
  request: LeaveRequest | null;
  now: Date;
};

type Props = {
  activity: Aktivitet;
  detail: MemberDetail;
  onRequestLeave: () => void;
};

export function MemberActivityInfo({ activity, detail, onRequestLeave }: Props) {
  const mayRequest = canRequestLeave(activity, detail.now);
  return (
    <View style={styles.leave}>
      <LeaveAction
        status={detail.request?.status}
        onRequest={mayRequest ? onRequestLeave : undefined}
      />
    </View>
  );
}

const styles = StyleSheet.create({
  leave: { paddingHorizontal: spacing.page },
});
