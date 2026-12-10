import { useEffect, useRef } from 'react';
import { listSavedVenues } from '../../api/savedVenues';
import { Button, ErrorText, SkeletonList } from '../ui';
import { useScreenDataOnMount } from '../../hooks/useScreenData';
import { type GuideStep } from '../ui/Guide';
import { VenueEditor } from './VenueEditor';
import { VenuePicker, type AddressField } from './VenuePicker';

export { NO_VENUES_MESSAGE, type AddressField } from './VenuePicker';

type ToggleProps = { editing: boolean; onToggle: () => void };

export function VenueEditButton({ editing, onToggle }: ToggleProps) {
  return <Button title={editing ? 'Klar' : 'Redigera'} variant="link" onPress={onToggle} />;
}

type Props = {
  value: string;
  onChange: (name: string) => void;
  editing: boolean;
  onEditingChange: (editing: boolean) => void;
  addressField?: AddressField;
};

export function VenueStep({ value, onChange, editing, onEditingChange, addressField }: Props) {
  const screen = useScreenDataOnMount(listSavedVenues);
  const venues = screen.data;

  const endEditing = useRef(onEditingChange);
  useEffect(() => {
    endEditing.current = onEditingChange;
  });
  useEffect(() => () => endEditing.current(false), []);

  if (!venues) {
    return (
      <>
        <ErrorText message={screen.error} />
        {screen.error ? null : <SkeletonList rows={3} />}
      </>
    );
  }

  if (editing) {
    return (
      <VenueEditor
        venues={venues}
        setVenues={screen.setData}
        value={value}
        onChange={onChange}
        loadError={screen.error}
      />
    );
  }

  return (
    <VenuePicker
      venues={venues}
      value={value}
      onChange={onChange}
      onAddFirst={() => onEditingChange(true)}
      addressField={addressField}
    />
  );
}

type StepOptions<A> = {
  question: string;
  editing: boolean;
  setEditing: (editing: boolean) => void;
  venueOf: (answers: A) => string;
  patch: (name: string) => Partial<A>;
  address?: (answers: A) => AddressField;
};

export function venueGuideStep<A>({
  question,
  editing,
  setEditing,
  venueOf,
  patch,
  address,
}: StepOptions<A>): GuideStep<A> {
  return {
    key: 'venue',
    question,
    label: 'Plats',
    summary: (a) => venueOf(a).trim(),
    canProceed: (a) => venueOf(a).trim() !== '',
    headerAction: () => <VenueEditButton editing={editing} onToggle={() => setEditing(!editing)} />,
    render: (a, update) => (
      <VenueStep
        value={venueOf(a)}
        onChange={(name) => update(patch(name))}
        editing={editing}
        onEditingChange={setEditing}
        addressField={address?.(a)}
      />
    ),
  };
}
