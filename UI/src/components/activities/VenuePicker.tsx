import { useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { MapPin } from 'lucide-react-native';
import type { SavedVenue } from '../../api/savedVenues';
import { Button, Field } from '../ui';
import { GuideOption } from '../ui/Guide';
import { colors, fonts, spacing, type } from '../../theme';

export const NO_VENUES_MESSAGE = 'Det finns inga sparade platser än.';

export type AddressField = 'first' | 'last';

const ADDRESS_LABEL: Record<AddressField, string> = {
  first: 'Adress till bortaplanen',
  last: 'Eller skriv en annan adress',
};

function typedAddressFrom(value: string, venues: SavedVenue[]) {
  const isSavedVenue = venues.some((v) => v.name === value);
  return isSavedVenue ? '' : value;
}

type Props = {
  venues: SavedVenue[];
  value: string;
  onChange: (name: string) => void;
  onAddFirst: () => void;
  addressField?: AddressField;
};

export function VenuePicker({ venues, value, onChange, onAddFirst, addressField }: Props) {
  const [typed, setTyped] = useState(() => typedAddressFrom(value, venues));

  const pickSaved = (name: string) => {
    setTyped('');
    onChange(name);
  };

  const typeAddress = (text: string) => {
    setTyped(text);
    onChange(text);
  };

  const savedList = (
    <SavedVenueList venues={venues} value={value} onPick={pickSaved} onAddFirst={onAddFirst} />
  );

  if (!addressField) return savedList;

  const field = <AddressInput position={addressField} value={typed} onChangeText={typeAddress} />;

  if (addressField === 'last') {
    return (
      <>
        {savedList}
        {field}
      </>
    );
  }

  return (
    <>
      {field}
      {venues.length > 0 ? <Text style={styles.listLabel}>Eller välj en sparad plats</Text> : null}
      {savedList}
    </>
  );
}

type SavedVenueListProps = {
  venues: SavedVenue[];
  value: string;
  onPick: (name: string) => void;
  onAddFirst: () => void;
};

function SavedVenueList({ venues, value, onPick, onAddFirst }: SavedVenueListProps) {
  if (venues.length === 0) {
    return (
      <View style={styles.empty}>
        <Text style={type.body}>{NO_VENUES_MESSAGE}</Text>
        <Button title="Lägg till den första platsen" onPress={onAddFirst} />
      </View>
    );
  }

  return (
    <>
      {venues.map((v) => {
        const selected = value === v.name;
        return (
          <GuideOption
            key={v.id}
            label={v.name}
            selected={selected}
            onPress={() => onPick(v.name)}
            icon={<MapPin size={22} color={selected ? colors.onPrimary : colors.icon} />}
          />
        );
      })}
    </>
  );
}

type AddressInputProps = {
  position: AddressField;
  value: string;
  onChangeText: (text: string) => void;
};

function AddressInput({ position, value, onChangeText }: AddressInputProps) {
  return (
    <View style={position === 'first' ? styles.addressFirst : styles.addressLast}>
      <Field
        label={ADDRESS_LABEL[position]}
        value={value}
        onChangeText={onChangeText}
        placeholder="Skriv adress"
        maxLength={120}
      />
    </View>
  );
}

const styles = StyleSheet.create({
  empty: { gap: spacing.md },
  addressFirst: { marginBottom: spacing.md },
  addressLast: { marginTop: spacing.sm },
  listLabel: { fontFamily: fonts.semibold, fontSize: 14, color: colors.textMuted, marginBottom: spacing.sm, marginHorizontal: 2 },
});
