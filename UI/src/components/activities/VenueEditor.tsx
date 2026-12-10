import { useState, type Dispatch, type SetStateAction } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { MapPin, X } from 'lucide-react-native';
import { createSavedVenue, deleteSavedVenue, type SavedVenue } from '../../api/savedVenues';
import { Button, Confirm, ErrorText, Field, useToast } from '../ui';
import { errorMessage } from '../../lib/errorMessage';
import { colors, fonts, radius, sizes, spacing, type } from '../../theme';

function byName(a: SavedVenue, b: SavedVenue) {
  return a.name.localeCompare(b.name, 'sv');
}

type NewVenueValues = { name: string; address: string };

const EMPTY_VALUES: NewVenueValues = { name: '', address: '' };

type Props = {
  venues: SavedVenue[];
  setVenues: Dispatch<SetStateAction<SavedVenue[] | null>>;
  value: string;
  onChange: (name: string) => void;
  loadError: string | null;
};

export function VenueEditor({ venues, setVenues, value, onChange, loadError }: Props) {
  const toast = useToast();
  const [values, setValues] = useState(EMPTY_VALUES);
  const [busy, setBusy] = useState(false);
  const [actionError, setActionError] = useState<string | null>(null);
  const [removing, setRemoving] = useState<SavedVenue | null>(null);

  const error = actionError ?? loadError;

  function update(change: Partial<NewVenueValues>) {
    setValues((current) => ({ ...current, ...change }));
  }

  const add = async () => {
    const trimmed = values.name.trim();
    if (!trimmed || busy) return;
    setBusy(true);
    setActionError(null);
    try {
      const created = await createSavedVenue({
        name: trimmed,
        address: values.address.trim() || null,
      });
      setVenues((list) => [...(list ?? []), created].sort(byName));
      onChange(created.name);
      setValues(EMPTY_VALUES);
      toast.show('Platsen är tillagd');
    } catch (e) {
      setActionError(errorMessage(e));
    } finally {
      setBusy(false);
    }
  };

  const remove = async (venue: SavedVenue) => {
    setRemoving(null);
    setBusy(true);
    setActionError(null);
    try {
      await deleteSavedVenue(venue.id);
      setVenues((list) => (list ?? []).filter((v) => v.id !== venue.id));
      if (value === venue.name) onChange('');
      toast.show('Platsen är borttagen');
    } catch (e) {
      setActionError(errorMessage(e));
    } finally {
      setBusy(false);
    }
  };

  return (
    <>
      {venues.map((v) => (
        <SavedVenueRow key={v.id} venue={v} disabled={busy} onRemove={() => setRemoving(v)} />
      ))}
      <View style={styles.add}>
        <Field
          label="Ny plats"
          value={values.name}
          onChangeText={(name) => update({ name })}
          maxLength={80}
        />
        <Field
          label="Adress (valfri)"
          value={values.address}
          onChangeText={(address) => update({ address })}
          maxLength={120}
        />
        <ErrorText message={error} />
        <Button title="Lägg till" disabled={!values.name.trim() || busy} onPress={() => void add()} />
      </View>
      <Confirm
        visible={removing !== null}
        title={`Ta bort ${removing?.name ?? ''}?`}
        message="Gamla träningar och matcher behåller sin plats."
        confirmLabel="Ta bort"
        onConfirm={() => removing && void remove(removing)}
        onCancel={() => setRemoving(null)}
      />
    </>
  );
}

type RowProps = { venue: SavedVenue; disabled: boolean; onRemove: () => void };

function SavedVenueRow({ venue, disabled, onRemove }: RowProps) {
  return (
    <View style={styles.row}>
      <MapPin size={22} color={colors.icon} />
      <View style={styles.rowText}>
        <Text style={styles.rowName}>{venue.name}</Text>
        {venue.address ? <Text style={type.meta}>{venue.address}</Text> : null}
      </View>
      <Pressable
        accessibilityRole="button"
        accessibilityLabel={`Ta bort ${venue.name}`}
        disabled={disabled}
        onPress={onRemove}
        style={styles.remove}
        hitSlop={8}
      >
        <X size={22} color={colors.icon} />
      </Pressable>
    </View>
  );
}

const styles = StyleSheet.create({
  row: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 12,
    minHeight: 58,
    backgroundColor: colors.surface,
    borderWidth: sizes.divider,
    borderColor: colors.border,
    borderRadius: radius,
    paddingVertical: 10,
    paddingLeft: 16,
    paddingRight: 8,
    marginBottom: 10,
  },
  rowText: { flex: 1 },
  rowName: { fontFamily: fonts.semibold, fontSize: 17, color: colors.text },
  remove: { minWidth: sizes.touch, minHeight: sizes.touch, alignItems: 'center', justifyContent: 'center' },
  add: { gap: spacing.sm, marginTop: spacing.sm },
});
