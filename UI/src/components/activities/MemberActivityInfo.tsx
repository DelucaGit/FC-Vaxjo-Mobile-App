import { StyleSheet, View } from 'react-native';
import type { LeaveRequest } from '../../api/leaveRequests';
import type { MyCoach } from '../../api/my';
import { canRequestLeave } from '../../lib/leave/leaveForActivity';
import type { Aktivitet } from '../../lib/activities/aktivitet';
import { spacing } from '../../theme';
import { LeaveAction } from '../home';
import { Empty, List, Row, RowTitle, SectionLabel } from '../ui';

export type MemberDetail = {
  coaches: MyCoach[];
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
    <>
      <View style={styles.leave}>
        <LeaveAction
          status={detail.request?.status}
          onRequest={mayRequest ? onRequestLeave : undefined}
        />
      </View>
      <SectionLabel title="Tränare" />
      {detail.coaches.length === 0 ? (
        <Empty text="Inga tränare" />
      ) : (
        <List>
          {detail.coaches.map((coach) => (
            <Row key={coach.id} testID={`coach-${coach.id}`}>
              <RowTitle>{coach.name ?? '–'}</RowTitle>
            </Row>
          ))}
        </List>
      )}
    </>
  );
}

const styles = StyleSheet.create({
  leave: { paddingHorizontal: spacing.page },
});
