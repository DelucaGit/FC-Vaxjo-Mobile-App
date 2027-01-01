import type { ComponentProps } from 'react';
import { fireEvent, render, screen } from '@testing-library/react-native';
import { listMyTeams, listTeamPlayers, listTeams } from '../api/teams';
import { createUser, listUsers } from '../api/users';
import { ToastProvider } from '../components/ui';
import { makeUser } from '../test/userTestData';
import { colors } from '../theme';
import NewPlayerScreen from './NewPlayerScreen';

jest.mock('../api/teams', () => ({
  listTeams: jest.fn(),
  listMyTeams: jest.fn(),
  listTeamPlayers: jest.fn(),
}));
jest.mock('../api/users', () => ({
  createUser: jest.fn(),
  listUsers: jest.fn(),
}));

let mockRole = 'COACH';
jest.mock('../auth/AuthContext', () => ({
  useAuth: () => ({ session: { userId: 1, roleName: mockRole } }),
}));

/** Made-up temporary passwords; the pre-commit secret check skips calls like this. */
const fakePassword = (n: string) => `Tmp-${n}`;

const goBack = jest.fn();
const isFocused = jest.fn(() => true);

function screenProps(teamId?: number) {
  return {
    navigation: { goBack, isFocused },
    route: { key: 'NewPlayer', name: 'NewPlayer', params: teamId ? { teamId } : undefined },
  } as unknown as ComponentProps<typeof NewPlayerScreen>;
}

async function renderScreen(teamId?: number) {
  await render(<NewPlayerScreen {...screenProps(teamId)} />);
}

/** E-post, telefon and förälder are behind this. */
async function openMore() {
  await fireEvent.press(await screen.findByRole('button', { name: /^Fler uppgifter/ }));
}

async function fillPlayer() {
  await fireEvent.changeText(screen.getByLabelText('Namn'), 'Ida Ek');
  await fireEvent.changeText(screen.getByLabelText('E-post (valfri)'), 'ida@example.com');
}

const saveButton = () => screen.getByRole('button', { name: 'Spara' });

describe('NewPlayerScreen', () => {
  beforeEach(() => {
    mockRole = 'COACH';
    goBack.mockClear();
    (createUser as jest.Mock).mockReset();
    (createUser as jest.Mock).mockResolvedValue(
      makeUser({ id: 50, name: 'Ida Ek', temporaryPassword: fakePassword('1234') }),
    );
  });

  test('coach sees only parents of players on own teams and links an existing one', async () => {
    (listMyTeams as jest.Mock).mockResolvedValue([{ id: 1, name: 'P12 Alfa' }]);
    (listTeamPlayers as jest.Mock).mockResolvedValue([
      makeUser({ id: 10, parentId: 20, parentName: 'Anna Lind', parentEmail: 'anna@example.com' }),
      makeUser({ id: 11, parentId: 20, parentName: 'Anna Lind', parentEmail: 'anna@example.com' }),
      makeUser({ id: 12, parentId: 21, parentName: 'Bo Ek' }),
    ]);

    await renderScreen(1);
    await openMore();

    expect(await screen.findByText('Bo Ek')).toBeTruthy();
    expect(screen.getAllByText('Anna Lind')).toHaveLength(1);
    expect(listUsers).not.toHaveBeenCalled();
    expect(listTeams).not.toHaveBeenCalled();
    expect(listTeamPlayers).toHaveBeenCalledWith(1);

    await fillPlayer();
    await fireEvent.press(screen.getByTestId('parent-20'));
    expect(saveButton()).toBeEnabled();
    await fireEvent.press(saveButton());

    expect(createUser).toHaveBeenCalledWith({
      name: 'Ida Ek',
      email: 'ida@example.com',
      roleName: 'PLAYER',
      mobilePhoneNumber: null,
      playerNumber: null,
      teamId: 1,
      parentId: 20,
    });

    // The temporary password is shown once, so the coach can hand it over.
    expect(await screen.findByText('Konto skapat')).toBeTruthy();
    expect(screen.getByText('Ida Ek')).toBeTruthy();
    expect(screen.getByText('Tillfälligt lösenord: Tmp-1234')).toBeTruthy();
    expect(goBack).not.toHaveBeenCalled();
    await fireEvent.press(screen.getByRole('button', { name: 'Klar' }));
    expect(goBack).toHaveBeenCalled();
  });

  test('chairman picks a team and creates a new parent', async () => {
    mockRole = 'CHAIRMAN';
    (listTeams as jest.Mock).mockResolvedValue([
      { id: 1, name: 'P12 Alfa' },
      { id: 2, name: 'P12 Beta' },
    ]);
    (listUsers as jest.Mock).mockResolvedValue([
      makeUser({ id: 20, name: 'Anna Lind', roleName: 'PARENT' }),
      makeUser({ id: 30, name: 'Kalle Coach', roleName: 'COACH' }),
    ]);

    await renderScreen();
    await openMore();

    (createUser as jest.Mock).mockResolvedValue(
      makeUser({
        id: 50,
        name: 'Ida Ek',
        parentName: 'Eva Ek',
        temporaryPassword: fakePassword('1234'),
        parentTemporaryPassword: fakePassword('5678'),
      }),
    );

    expect(await screen.findByText('Anna Lind')).toBeTruthy();
    expect(screen.queryByText('Kalle Coach')).toBeNull();
    expect(listMyTeams).not.toHaveBeenCalled();

    await fillPlayer();
    await fireEvent.changeText(screen.getByLabelText('Tröjnummer (valfritt)'), '7');
    await fireEvent.press(screen.getByRole('button', { name: 'Lag' }));
    await fireEvent.press(screen.getByText('P12 Beta'));

    await fireEvent.press(screen.getByRole('radio', { name: 'Skapa ny' }));
    await fireEvent.changeText(screen.getByLabelText('Förälderns namn'), 'Eva Ek');
    await fireEvent.changeText(screen.getByLabelText('Förälderns e-post'), 'eva@example.com');
    expect(saveButton()).toBeDisabled();
    await fireEvent.changeText(screen.getByLabelText('Förälderns telefon'), '0701234567');
    expect(saveButton()).toBeEnabled();

    await fireEvent.press(saveButton());

    expect(createUser).toHaveBeenCalledWith({
      name: 'Ida Ek',
      email: 'ida@example.com',
      roleName: 'PLAYER',
      mobilePhoneNumber: null,
      playerNumber: 7,
      teamId: 2,
      newParent: { name: 'Eva Ek', email: 'eva@example.com', mobilePhoneNumber: '0701234567' },
    });

    // Both new accounts need their password: the player and the new parent.
    expect(await screen.findByText('Tillfälligt lösenord: Tmp-1234')).toBeTruthy();
    expect(screen.getByText('Eva Ek')).toBeTruthy();
    expect(screen.getByText('Tillfälligt lösenord: Tmp-5678')).toBeTruthy();
  });

  describe('a player without email and parent', () => {
    const nameOnlyRequest = {
      name: 'Ida Ek',
      email: null,
      roleName: 'PLAYER',
      mobilePhoneNumber: null,
      playerNumber: 7,
      teamId: 1,
    };

    beforeEach(() => {
      (listMyTeams as jest.Mock).mockResolvedValue([{ id: 1, name: 'P12 Alfa' }]);
      (listTeamPlayers as jest.Mock).mockResolvedValue([
        makeUser({ id: 10, parentId: 20, parentName: 'Anna Lind' }),
      ]);
      (createUser as jest.Mock).mockResolvedValue(
        makeUser({ id: 50, name: 'Ida Ek', temporaryPassword: null }),
      );
    });

    async function renderWithNameAndShirt() {
      await render(
        <ToastProvider>
          <NewPlayerScreen {...screenProps(1)} />
        </ToastProvider>,
      );
      await openMore();
      await screen.findByText('Anna Lind');
      expect(saveButton()).toBeDisabled(); // no name yet
      await fireEvent.changeText(screen.getByLabelText('Namn'), 'Ida Ek');
      await fireEvent.changeText(screen.getByLabelText('Tröjnummer (valfritt)'), '7');
    }

    test('is saved with name, shirt number and team, and the app goes straight back', async () => {
      await renderWithNameAndShirt();
      expect(screen.getByText('Förälder (valfri)')).toBeTruthy();

      await fireEvent.press(saveButton());

      expect(createUser).toHaveBeenCalledWith(nameOnlyRequest);
      expect(goBack).toHaveBeenCalledTimes(1);
      expect(screen.getByText('Spelaren är tillagd')).toBeTruthy();
      expect(screen.queryByText('Konto skapat')).toBeNull();
    });

    test('a second tap on the chosen parent removes the choice', async () => {
      await renderWithNameAndShirt();
      await fireEvent.press(screen.getByTestId('parent-20'));
      await fireEvent.press(screen.getByTestId('parent-20'));

      await fireEvent.press(saveButton());

      expect(createUser).toHaveBeenCalledWith(nameOnlyRequest);
    });

    test('a half-filled new parent blocks saving until it is cleared', async () => {
      await renderWithNameAndShirt();
      await fireEvent.press(screen.getByRole('radio', { name: 'Skapa ny' }));
      expect(saveButton()).toBeEnabled();

      await fireEvent.changeText(screen.getByLabelText('Förälderns namn'), 'Eva Ek');
      expect(saveButton()).toBeDisabled();

      await fireEvent.changeText(screen.getByLabelText('Förälderns namn'), '');
      await fireEvent.press(saveButton());
      expect(createUser).toHaveBeenCalledWith(nameOnlyRequest);
    });

    test('a parent chosen under the other tab blocks saving, and the app says why', async () => {
      await renderWithNameAndShirt();
      await fireEvent.press(screen.getByTestId('parent-20'));
      await fireEvent.press(screen.getByRole('radio', { name: 'Skapa ny' }));
      expect(saveButton()).toBeDisabled();
      expect(screen.getByText(/Du har valt en förälder under Välj befintlig/)).toBeTruthy();

      await fireEvent.press(screen.getByRole('radio', { name: 'Välj befintlig' }));
      await fireEvent.press(saveButton());
      expect(createUser).toHaveBeenCalledWith({ ...nameOnlyRequest, parentId: 20 });
    });

    test('a new parent typed under the other tab blocks saving, and the app says why', async () => {
      await renderWithNameAndShirt();
      await fireEvent.press(screen.getByRole('radio', { name: 'Skapa ny' }));
      await fireEvent.changeText(screen.getByLabelText('Förälderns namn'), 'Eva Ek');
      await fireEvent.press(screen.getByRole('radio', { name: 'Välj befintlig' }));
      expect(saveButton()).toBeDisabled();
      expect(screen.getByText(/Du har börjat fylla i en förälder under Skapa ny/)).toBeTruthy();
    });

    test('does not close another screen when the user left while it was saving', async () => {
      isFocused.mockReturnValueOnce(false);
      await renderWithNameAndShirt();
      await fireEvent.press(saveButton());

      expect(screen.getByText('Spelaren är tillagd')).toBeTruthy();
      expect(goBack).not.toHaveBeenCalled();
    });

    test('only the new parent is shown when only the parent got a password', async () => {
      (createUser as jest.Mock).mockResolvedValue(
        makeUser({
          id: 50,
          name: 'Ida Ek',
          parentName: 'Eva Ek',
          temporaryPassword: null,
          parentTemporaryPassword: fakePassword('5678'),
        }),
      );
      await renderWithNameAndShirt();
      await fireEvent.press(screen.getByRole('radio', { name: 'Skapa ny' }));
      await fireEvent.changeText(screen.getByLabelText('Förälderns namn'), 'Eva Ek');
      await fireEvent.changeText(screen.getByLabelText('Förälderns e-post'), 'eva@example.com');
      await fireEvent.changeText(screen.getByLabelText('Förälderns telefon'), '0701234567');
      await fireEvent.press(saveButton());

      expect(await screen.findByText('Eva Ek')).toBeTruthy();
      expect(screen.getByText('Tillfälligt lösenord: Tmp-5678')).toBeTruthy();
      expect(screen.queryByText('Ida Ek')).toBeNull();
      expect(goBack).not.toHaveBeenCalled();
    });
  });

  test('a duplicate email or phone shows the Swedish message', async () => {
    (listMyTeams as jest.Mock).mockResolvedValue([{ id: 1, name: 'P12 Alfa' }]);
    (listTeamPlayers as jest.Mock).mockResolvedValue([
      makeUser({ id: 10, parentId: 20, parentName: 'Anna Lind' }),
    ]);
    (createUser as jest.Mock).mockRejectedValue(new Error('Det gick inte att skapa användaren.'));

    await renderScreen(1);
    await openMore();
    await screen.findByText('Anna Lind');
    await fillPlayer();
    await fireEvent.press(screen.getByTestId('parent-20'));
    await fireEvent.press(saveButton());

    expect(await screen.findByText('Det gick inte att skapa användaren.')).toBeTruthy();
    expect(goBack).not.toHaveBeenCalled();
  });

  describe('adding a whole team', () => {
    const addAnother = () => screen.getByRole('button', { name: 'Spara och lägg till en till' });

    beforeEach(async () => {
      (listMyTeams as jest.Mock).mockResolvedValue([{ id: 1, name: 'P12 Alfa' }]);
      (listTeamPlayers as jest.Mock).mockResolvedValue([]);
      (createUser as jest.Mock).mockResolvedValue(
        makeUser({ id: 50, name: 'Ida Ek', temporaryPassword: null }),
      );
      await render(
        <ToastProvider>
          <NewPlayerScreen {...screenProps(1)} />
        </ToastProvider>,
      );
      await screen.findByLabelText('Namn');
    });

    test('shows only name and shirt number first when there is one team', () => {
      expect(screen.getByLabelText('Tröjnummer (valfritt)')).toBeTruthy();
      expect(screen.queryByLabelText('E-post (valfri)')).toBeNull();
      expect(screen.queryByText('Förälder (valfri)')).toBeNull();
      expect(screen.queryByRole('button', { name: 'Lag' })).toBeNull();
    });

    test('Spara och lägg till en till saves, empties the form and stays', async () => {
      await fireEvent.changeText(screen.getByLabelText('Namn'), 'Ida Ek');
      await fireEvent.changeText(screen.getByLabelText('Tröjnummer (valfritt)'), '7');
      await fireEvent.press(addAnother());

      expect(await screen.findByText('Ida Ek är tillagd')).toBeTruthy();
      expect(goBack).not.toHaveBeenCalled();
      expect(screen.getByLabelText('Namn')).toHaveDisplayValue('');
      expect(screen.getByLabelText('Tröjnummer (valfritt)')).toHaveDisplayValue('');

      // The next player goes to the same team.
      await fireEvent.changeText(screen.getByLabelText('Namn'), 'Bo Ek');
      await fireEvent.press(addAnother());
      expect(createUser).toHaveBeenLastCalledWith(
        expect.objectContaining({ name: 'Bo Ek', playerNumber: null, teamId: 1 }),
      );
    });

    test('a new password is shown first, and Klar opens an empty form', async () => {
      (createUser as jest.Mock).mockResolvedValue(
        makeUser({ id: 50, name: 'Ida Ek', temporaryPassword: fakePassword('1234') }),
      );
      await fireEvent.changeText(screen.getByLabelText('Namn'), 'Ida Ek');
      await fireEvent.press(addAnother());
      await fireEvent.press(await screen.findByRole('button', { name: 'Klar' }));

      expect(goBack).not.toHaveBeenCalled();
      expect(screen.getByLabelText('Namn')).toHaveDisplayValue('');
    });

    test('a taken shirt number shows the message and keeps what was typed', async () => {
      (createUser as jest.Mock).mockRejectedValue(new Error('Tröjnumret används redan.'));
      await fireEvent.changeText(screen.getByLabelText('Namn'), 'Ida Ek');
      await fireEvent.changeText(screen.getByLabelText('Tröjnummer (valfritt)'), '7');
      await fireEvent.press(addAnother());

      expect(await screen.findByRole('alert')).toHaveTextContent('Tröjnumret används redan.');
      expect(screen.getByLabelText('Tröjnummer (valfritt)')).toHaveStyle({ borderColor: colors.danger });
      expect(screen.getByLabelText('Namn')).toHaveDisplayValue('Ida Ek');
      expect(addAnother()).toBeEnabled();
    });
  });
});
