import { screen } from '@testing-library/react-native';

type Rendered = ReturnType<typeof screen.toJSON>;
type RenderedElement = NonNullable<Rendered>;

const MISSING_VALUE = /\b(null|undefined)\b/;
/** A "·" with nothing before it, nothing after it, or two in a row. */
const STRAY_SEPARATOR = /^\s*·|·\s*$|·\s*·/;

function allElements(element: RenderedElement): RenderedElement[] {
  const children = (element.children ?? []).filter((child) => typeof child !== 'string');
  return [element, ...children.flatMap(allElements)];
}

/** The text of a <Text>, including any <Text> inside it. */
function textOf(element: RenderedElement): string {
  return (element.children ?? [])
    .map((child) => (typeof child === 'string' ? child : textOf(child)))
    .join('');
}

/**
 * Fails when the screen shows, or a screen reader would read, "null", "undefined",
 * an empty text or a stray "·". An empty input is fine: that is how a form starts.
 */
export function expectNoBrokenText(): void {
  const root = screen.toJSON();
  if (!root) {
    throw new Error('Nothing is rendered');
  }
  const elements = allElements(root);
  const texts = elements.filter((element) => element.type === 'Text').map(textOf);
  const labels = elements
    .map((element) => element.props.accessibilityLabel)
    .filter((label) => label !== undefined)
    .map(String);
  const inputValues = elements
    .filter((element) => element.type === 'TextInput')
    .map((element) => String(element.props.value ?? ''));

  const shown = [...texts, ...labels];
  // Guards the check itself: no texts would mean that it looks in the wrong place.
  expect(texts).not.toHaveLength(0);
  expect(shown.filter((text) => text.trim() === '')).toEqual([]);
  expect(shown.filter((text) => STRAY_SEPARATOR.test(text))).toEqual([]);
  expect([...shown, ...inputValues].filter((text) => MISSING_VALUE.test(text))).toEqual([]);
}
