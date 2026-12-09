import { isMember, roleLabel } from './roles';

describe('club roles', () => {
  test('player and parent are members, chairman is not', () => {
    expect(isMember('PLAYER')).toBe(true);
    expect(isMember('PARENT')).toBe(true);
    expect(isMember('CHAIRMAN')).toBe(false);
  });

  test('labels include Ordförande and keep an unknown role readable', () => {
    expect(roleLabel('CHAIRMAN')).toBe('Ordförande');
    expect(roleLabel('COACH')).toBe('Tränare');
    expect(roleLabel('ADMIN')).toBe('Admin');
    expect(roleLabel('PLAYER')).toBe('Spelare');
    expect(roleLabel('PARENT')).toBe('Förälder');
    expect(roleLabel('GUEST')).toBe('GUEST');
    expect(roleLabel(null)).toBe('');
  });
});
