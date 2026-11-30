import { Empty, List, Row, RowTitle, SectionLabel } from '../ui';

export type Coach = { id: number; name: string | null };

export function CoachList({ coaches }: { coaches: Coach[] }) {
  return (
    <>
      <SectionLabel title="Tränare" />
      {coaches.length === 0 ? (
        <Empty text="Inga tränare" />
      ) : (
        <List>
          {coaches.map((coach) => (
            <Row key={coach.id} testID={`coach-${coach.id}`}>
              <RowTitle>{coach.name ?? '–'}</RowTitle>
            </Row>
          ))}
        </List>
      )}
    </>
  );
}
