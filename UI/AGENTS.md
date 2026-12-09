This is an Expo/React Native mobile application. Prioritize mobile-first patterns, performance, and cross-platform compatibility.

## Expo has changed — do not trust your training data

Expo ships breaking changes every SDK release. APIs you remember are likely renamed, moved, or removed. Before writing any code that touches an Expo, EAS, or React Native API:

1. Read the major version of the `expo` package in `package.json`.
2. Fetch the matching versioned docs: `https://docs.expo.dev/versions/v<major>.0.0/`
3. For anything else, fetch https://docs.expo.dev/llms.txt — an index of all Expo docs with corrections to common LLM misconceptions. Follow its links to the specific page you need; never answer from memory.

## Commands

Use `bunx` instead of `npx` if the project uses bun (`bun.lock` present).

```bash
npx expo install <package>  # ALWAYS use instead of npm/yarn/pnpm/bun add — resolves SDK-compatible versions
npx expo start              # start the dev server
npx expo lint               # lint
npx tsc --noEmit            # typecheck
npx expo-doctor             # diagnose dependency and config issues
npx expo install --fix      # fix incompatible package versions
```

Run lint and typecheck before declaring any task done.

## Navigation & Routing

- This app uses **React Navigation** (`@react-navigation/native` + `@react-navigation/native-stack`), **not** Expo Router. See `docs/adr/0005-react-navigation-behalls.md` and `docs/adr/0012-meny-i-stallet-for-flikar.md`.
- `App.tsx` holds the `NavigationContainer`; after login `src/navigation/MainStack.tsx` is one native stack, and the role-based menu comes from `src/navigation/menuForRole.ts`. There is no tab bar. Screens live in `src/screens/`. There is no `src/app/` route folder.
- Use `useNavigation`, `useFocusEffect` and typed props from `@react-navigation/*`. Do not add `expo-router` or migrate to file-based routing without a new ADR.
- Docs: https://reactnavigation.org/docs/getting-started

## Where code lives

Each folder under `src/` has one job, so a reader knows where to look without searching.

| Folder | Holds | Must not |
|---|---|---|
| `api/` | One function per endpoint, and the types from the API contract | Hold Swedish text or navigate |
| `auth/` | Login: the session, token storage, roles and permissions | |
| `lib/` | Pure functions: data in, answer out (dates, labels, validation) | Import React, call the API or navigate |
| `hooks/` | Custom hooks such as `useScreenData`, `useRefresh` and `useTeamRoster` | |
| `components/` | UI pieces that render and are reused across screens | Hold `.ts` files with plain logic |
| `screens/` | One screen per file | |
| `navigation/` | The stack, the menu and the routes | |
| `test/` | Test helpers and test data builders | Be imported by production code |
| `theme/` | Colors, sizes and fonts | |

To decide between `lib/` and somewhere else, ask: "Can I test this function without rendering anything and without the network?" If yes, it belongs in `lib/`.

Names follow the naming rule in the root `CLAUDE.md`: English in code, Swedish only in text the user sees.

## How a screen file is ordered

Every file in `src/screens/` follows the same order, so a reader knows where to look:

1. `type Props` and constants.
2. Plain helper functions outside the component (`loadX`, `xValuesFrom`, `toXInput`, labels), or in `lib/`.
3. The screen component, in this order:
   1. route params, `useAuth`, `useToast`
   2. data: one call to `useScreenData` or `useScreenDataOnMount`
   3. state: form `values`, then `saving`, `actionError` and which dialog is open
   4. derived values (`canSave`, `isPlayer`)
   5. handlers: `goBack`, `save`, `openX`
   6. early returns for loading and errors
   7. JSX: `<Screen>`, then the error, then skeleton / empty / content, then dialogs
4. Small row components used only by this screen.
5. `styles` last.

Rules:
- One screen per file.
- No `useEffect` to fetch data in a screen; use `useScreenData` or `useScreenDataOnMount`.
- At most one level of `? :` in JSX. If more is needed, extract a small function or component.

`TeamsScreen.tsx`, `UsersScreen.tsx` and `PlayerViewScreen.tsx` already follow this order.

## Building with EAS

Use EAS to build, sign, and submit the app in the cloud (`eas build`, `eas submit`) and to ship over-the-air updates (`eas update`) — no local Xcode or Android Studio required. Run EAS CLI as `bunx eas-cli <command>` in Bun projects, or `npx eas-cli@latest <command>` otherwise; substitute that for bare `eas` in docs examples.
Docs: https://docs.expo.dev/eas/index.md

## Rules

- If `ios/` and `android/` directories do not exist, they are generated (Continuous Native Generation). Never create or edit them by hand — configure native behavior in `app.json` and config plugins.
- Expo Go only includes its bundled native modules. After adding a library with native code, the app needs a development build: `npx expo run:ios|android` locally, or `eas build --profile development`.
- Prefer recommended Expo modules over third-party libraries, and check your available skills before adding dependencies. Docs: https://docs.expo.dev/versions/latest/index.md
