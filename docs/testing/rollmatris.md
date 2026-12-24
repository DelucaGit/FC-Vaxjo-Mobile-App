# Rollmatris (S1-6a)

Senast uppdaterad: 2026-11-10, inga spelardata publikt (ADR 0007). Tröjnumrets 404 är "User not found". Inaktiv refresh är 401.

Det här är målet för vem som får anropa varje endpoint, och vilka personfält svaret får innehålla.
Källan är `docs/api/openapi.yaml` (`x-roles`, `x-scope`, `x-pii`, och `x-roles-planned` / `x-scope-planned` där de finns) plus ADR 0006.
Kolumnen **Kod idag** är vad Spring Security och servicen faktiskt gör på den här grenen.

Testerna ligger i `API/src/test/java/se/fcvaxjo/api/security/access/`.
Ett test = en mening: vem, vilket anrop, vad som ska hända.
Den påhittade klubben (Lag Alfa / Lag Beta) laddas i `ClubFixture` före varje test.

## Så kör du testerna

Från mappen `API`:

```bash
./mvnw test
```

Det är standardbygget. Det kör alla tester, och det är grönt.

| Story | Gap-analys | Vad testerna mäter | I `./mvnw test` |
|---|---|---|---|
| S1-1 | Topp 5, punkt 1 | Inga seed-lösenord och ingen demoklubb i testprofilen | Gröna (`TestProfileSafetyTest`) |
| S1-2 | Topp 5, punkt 2 | Läsningar läcker e-post och telefon till fel roll | Tränarens laggräns är grön (S1-10). Spelarens egen rad döljer förälderns namn, e-post och telefon (F6). Inga `known-gap`-tester är kvar |
| S1-3 | Topp 5, punkt 3 | COACH kan skapa, ändra och mjukradera spelare i ett annat lag | `CoachUserWriteScopeTest` är grön och körs i vanliga bygget |
| S1-4 | Topp 5, punkt 4 | Inaktiv token ska nekas. GET av den inaktiva raden är 404 för ADMIN och CHAIRMAN, och 403 för PLAYER, PARENT och COACH (F3) | Token-testerna är gröna. GET-testerna är gröna efter F3. Taggen `known-gap` är borta |
| ADR 0006 | Inte en egen topp-punkt. `x-roles-planned` | CHAIRMAN får skapa lag (PR #26), koppla eller ta bort en tränare (S1-7), skapa/ändra/ta bort spelare (S1-3) och byta en spelare till tränare (S1-8) | De testerna är gröna i `ChairmanAccessTest` och `TeamAccessTest` |
| GAP-6 | Övriga, punkt 6 | 404-texten ekar det sökta telefonnumret | Grön (S1-12). Testet i `PiiLeakTest` körs i vanliga bygget. Texten är "User not found" |

Punkt 5 (JWT-hemlighet utan standardvärde) är redan åtgärdad. `TestProfileSafetyTest` kontrollerar att testprofilen har en tillräckligt lång testnyckel och att appen startar mot H2.

Gap-analysen skriver inte själv ut id:n S1-1..S1-4. Kopplingen ovan följer numreringen i topp 5, så S1-2 är punkt 2.

## Så läser du ett test

Exempel: `coachFromOtherTeam_cannotSeePlayerPhoneNumber`.

1. **Arrange.** `ClubFixture` har redan skapat Lag Alfa med en spelare och en föräldertelefon. Den som anropar är `Actor.COACH_BETA`, tränaren för det andra laget.
2. **Act.** `GET /api/teams/{alfa}/players`.
3. **Assert.** Status 403.
4. **Varför.** `parentMobilePhoneNumber` är `x-pii`. En tränare får se det bara för sitt eget lag (ADR 0006, S1-10). Testet är grönt: koden svarar 403.

## Fält

`FetchUserResponse` används av användarlistan, sök, tränarlistan och spelarlistan. Personfält (`x-pii`): `name`, `email`, `mobilePhoneNumber`, `parentName`, `parentEmail`, `parentMobilePhoneNumber`.

| Vem | Vilka kontaktfält |
|---|---|
| ADMIN | Alla användare |
| CHAIRMAN | Alla användare (klubbroll, ADR 0006). Koden släpper in det av misstag, för läsningarna saknar rollkontroll |
| COACH, eget lag | Spelare, föräldrar och tränare i laget. Förälderns telefon behövs för att driva laget |
| COACH, annat lag | Inga |
| PLAYER | Bara sin egen rad, och inte förälderns telefon eller e-post (föräldern är en annan person) |
| PARENT, eget barn | Barnets namn och schema via `/api/my`. Inte klubbkatalogen |
| PARENT, annat barn | Inga |

Medlemsdatum (#85): `memberSince` (sätts när användaren skapas) och `memberUntil` (sätts vid mjukradering, annars null). Båda är `x-pii`. ADMIN, CHAIRMAN och COACH ser dem på de rader de redan når. PLAYER och PARENT får null, även på sin egen rad. Gamla rader har null i `memberSince`, vilket betyder "medlem sedan tidigare". Testerna finns i `MemberDatesAccessTest`.

`TeamResponse` har bara id och namn. Inget `x-pii`. Alla inloggade får lista lag.

`AttendanceResponse`: `playerName` och `status` är `x-pii`. Bara ADMIN och lagets tränare. Ingen e-post och ingen föräldertelefon i det svaret.

`MyChildResponse` / `MyTrainingResponse`: barnets namn (och närvarostatus). Ingen e-post, ingen telefon.

## Endpoint för endpoint

Status nedan är målet. "Kod idag" är kort. Där målet redan stämmer är testet grönt. Där det inte stämmer pekar raden på storyn.

### Auth

| Anrop | Mål | Kod idag |
|---|---|---|
| `POST /api/auth/login` | Publik. 200 för aktiv användare. Fel lösenord, okänd e-post och inaktiv ger samma 401 | Stämmer (S1-9). Saknad e-post eller lösenord är fortfarande 400. En spelare utan e-post har inget lösenord och kan inte logga in (`PlayerWithoutEmailAccessTest`, #306) |
| `POST /api/auth/login`, spärr (#64, ADR 0008) | 429 i 15 minuter, även med rätt lösenord, efter 5 misslyckade försök per e-post+IP, 30 per IP eller 20 per e-post. Samma e-post från annan IP släpps fram tills 20. Lyckad inloggning nollställer e-post+IP och e-post. Intern IP (proxy) ger e-post ensam vid 5. Falska `X-Real-IP`/`X-Forwarded-For` ignoreras utan betrodd proxy. 429-svaret innehåller ingen IP | Stämmer (`LoginRateLimitTest`, `LoginAttemptLimiterTest`, styrbar klocka; `LoginClientIpServerTest` med riktig Tomcat och `X-Real-IP`). Okänd e-post räknas likadant |
| `POST /api/auth/change-password` | Inloggad, bara sitt eget lösenord. Inaktiv token ska få 401 | Stämmer. Inaktiv token får 401 i filtret |
| `POST /api/auth/refresh` | Inloggad och aktiv. Inaktiv får 401 | Inaktiv token får 401. Texten är "Login required", samma som övriga nekade token (F11) |

### Användare

| Anrop | ADMIN | CHAIRMAN | COACH eget lag | COACH annat lag | PLAYER | PARENT eget barn | PARENT annat barn | Kod idag |
|---|---|---|---|---|---|---|---|---|
| `GET /api/users` | 200, all PII | 200, all PII | 403 (hela klubben) | 403 | 403 | 403 | 403 | 200 för ADMIN och CHAIRMAN. 403 för COACH, PLAYER och PARENT. **S1-10** |
| `GET /api/users/{id}` | 200 för aktiv. 404 för inaktiv och för saknat id | 200 för aktiv. 404 för inaktiv och för saknat id | 200 i eget lag, 403 annars. 403 för inaktiv och för saknat id | 403 för aktiv. 403 för inaktiv | 200 bara sig själv, utan förälderns namn, e-post och telefon. 403 för andra. 403 för inaktiv | 403. 403 för inaktiv | 403 för aktiv. 403 för inaktiv | COACH är begränsad till egna lag och ser förälderns fält. Spelaren ser inget av de tre fälten (F6). Inaktiv rad är 404 för ADMIN och CHAIRMAN, och 403 för de andra tre (F3). **S1-10**, **S1-13**, **F3**, **F6** |
| `POST /api/users/search` | 200 | 200 | 200 bara eget lag | tomt | 403 | 403 | 403 | Kroppen har exakt ett av name, playerNumber, phone. GET är 405. COACH ser bara egna lag. Saknat telefonnummer och saknat tröjnummer ger 404 "User not found". **F1**, **S1-10**, **S1-12**, **F2** |
| `POST /api/users` | 201 | 201 spelare, förälder eller tränare. Inte ADMIN | 201 PLAYER i eget lag, och förälder bara som `newParent` på den spelaren | 403 | 403 | 403 | 403 | Beslut (b) är stängt. En tränare som skapar en fristående förälder får 400. ADMIN och CHAIRMAN får skapa förälder fritt (`ParentCreationAccessTest`). E-post och förälder är valfria för en spelare och krävs inte av varandra; övriga roller måste ha e-post, annars 400. En spelare utan e-post får inget lösenord (`PlayerWithoutEmailAccessTest`). #306 |
| `PUT /api/users/{id}/player` | 200 | 200 alla lag | 200 eget lag | 403 | 403 | 403 | 403 | Stämmer efter S1-3. En spelare utan e-post kan ändras men inte få en e-post (400). En spelare med e-post kan byta den men inte ta bort den (400). En tränare för ett annat lag får samma 403 även om hen skickar en e-post (`EditPlayerWithoutEmailAccessTest`, #307) |
| `DELETE /api/users/{id}` | 204 | 204 | 204 eget lag | 403 | 403 | 403 | 403 | Stämmer efter S1-3 |
| `PUT /api/users/{id}/role` | 200 vilken roll som helst | 200 bara PLAYER till COACH, inte egen roll, inte ADMIN/CHAIRMAN | 403 | 403 | 403 | 403 | 403 | Stämmer efter S1-8 (`RoleChangeAccessTest`). När en COACH får en annan roll tas tränarkopplingarna bort, så hen syns inte i lagets tränarlistor och får inte tillbaka gamla lag (#300). En användare utan e-post ger 400 för ADMIN och CHAIRMAN, och rollen ändras inte (`PlayerWithoutLoginAccessTest`, #310) |
| `POST /api/users/{id}/password-reset` | 200 alla utom sig själv (403) | 200 utom ADMIN, CHAIRMAN och sig själv (403) | 403 | 403 | 403 | 403 | 403 | Nytt tillfälligt lösenord visas en gång, `mustChangePassword` blir true, gammal token ger 401. Saknat eller inaktivt id är 404. #128. En användare utan e-post ger 400 för ADMIN och CHAIRMAN, och inget lösenord sparas (`PlayerWithoutLoginAccessTest`, #310) |

Rollreglerna för skapa, byta roll och återställa lösenord står på ett ställe i varje del (#252): `RolePolicy` i API:t och `UI/src/auth/permissions.ts` i appen. Båda testas mot samma tabell, `docs/testing/role-rules.csv`, med alla par av roller. Kolumnen `api` är vad API:t svarar, `app` är vad appen visar. De skiljer sig bara på en rad: ADMIN får byta sin egen roll i API:t, men appen döljer det så att admin inte låser ute sig själv.

Beslut (b), stängt: en tränare får skapa en förälder bara tillsammans med en aktiv spelare i ett lag hen tränar (`newParent` på den spelaren). Allt annat om den föräldern är 400, inklusive en fristående `PARENT`. ADMIN och CHAIRMAN får skapa en förälder utan barn. En inaktiv förälder syns inte i `parentName`, `parentEmail` eller `parentMobilePhoneNumber`. Att koppla en spelare till en inaktiv förälder, eller till någon som inte är PARENT, är 400.

F7: när en tränare skapar en användare och e-post eller telefon redan finns, är svaret 400 `Could not create the user`. Samma text i eget lag och i ett annat lag, och samma text för båda fälten. ADMIN och CHAIRMAN behåller de exakta texterna. Ett tröjnummer som redan finns är samma 400 för tränaren, och `Shirt number already in use` för ADMIN och CHAIRMAN (F10).

### Lag

| Anrop | ADMIN | CHAIRMAN | COACH eget | COACH annat | PLAYER | PARENT | Kod idag |
|---|---|---|---|---|---|---|---|
| `GET /api/teams` och `GET /api/teams/{id}` | 200, inga personfält | 200 | 200 | 200 | 200 | 200 | Stämmer |
| `GET /api/teams/{id}/coaches` | 200 med telefon/e-post | 200 | 200 | 403 | 403 | 403 | Stämmer efter S1-10. COACH bara egna lag. PLAYER och PARENT 403 |
| `GET /api/teams/{id}/players` | 200 med föräldratelefon | 200 | 200 med föräldratelefon | 403 | 403 | 403 | Stämmer efter S1-10. COACH bara egna lag. PLAYER och PARENT 403 |
| `POST /api/teams` | 201 | 201 | 403 | 403 | 403 | 403 | Stämmer efter PR #26. `x-roles` är ADMIN och CHAIRMAN |
| `POST` / `DELETE .../coaches` | 201 / 204 | 201 / 204 | 403 | 403 | 403 | 403 | ADMIN och CHAIRMAN. Stämmer efter S1-7. `x-roles` är ADMIN och CHAIRMAN |

### Träningar

`x-roles`: ADMIN, CHAIRMAN och COACH. `x-scope`: ADMIN och CHAIRMAN alla lag. COACH bara lag i `team_coaches`. PLAYER och PARENT: 403.
Det gäller lista, hämta, skapa, lista närvaro och markera närvaro.

Kod idag: stämmer efter S1-11. Närvarosvaret har spelarens namn, inte e-post och inte förälderns telefon.

`PUT /api/trainings/{id}` ändrar tid, plats och titel. Laget ändras inte.
`PUT /api/trainings/{id}/cancellation` sätter CANCELLED och en valfri orsak. Raden raderas inte. Närvaron ligger kvar, men ny närvaro är 400 "This training is cancelled".
Samma URL med `cancelled=false` aktiverar träningen igen: SCHEDULED och tom orsak, och närvaro går att markera igen. Samma roller och lag som när den ställs in; COACH för annat lag och PLAYER/PARENT får 403.
PLAYER och PARENT ser `trainingStatus` CANCELLED i `GET /api/my/trainings`. Personal ser `status` i lagets lista.

Kod idag: stämmer. Anonymt anrop är 401.

#### Träningsserie (issue #129)

| Anrop | ADMIN | CHAIRMAN | COACH eget lag | COACH annat lag | PLAYER | PARENT | Anonym | Kod idag |
|---|---|---|---|---|---|---|---|---|
| `POST /api/trainings/series` | 201 | 201 | 201 | 403 | 403 | 403 | 401 | Stämmer (`TrainingSeriesAccessTest`) |

- Skapar vanliga, separata träningar, en per datum i `fromDate`–`toDate` vars veckodag finns i `weekdays`. Ingen serie sparas.
- Passerade datum (svensk tid) hoppas över för alla roller, även ADMIN. Svaret är bara de skapade träningarna.
- Fler än 60 träningar, `toDate` före `fromDate`, tom `weekdays` eller `endTime` som inte är efter `startTime` ger 400. Allt i en transaktion: vid fel skapas inget.

#### Frysta närvarolistor (issue #86, ADR 0010)

| Anrop | ADMIN | CHAIRMAN | COACH eget lag | COACH annat lag | PLAYER | PARENT | Anonym | Kod idag |
|---|---|---|---|---|---|---|---|---|
| `PUT /api/trainings/{id}/attendance/lock` ("Klar") | 200 | 200 | 200 | 403 | 403 | 403 | 401 | Stämmer. Okänt id: ADMIN och CHAIRMAN 404, COACH 403 (samma som för ett annat lag). Inställd träning 400 |

- Öppen lista är levande: alla aktiva PLAYER i laget just nu, med sparad status eller `null`. `POST /api/trainings` kopierar inte spelare.
- "Klar" kräver att alla på listan är markerade, annars 400 "All players must be marked before the attendance list can be frozen". Lag utan spelare kan frysas. Redan fryst: 200 och inget ändras.
- Närvarofönster (issue #124): markera och "Klar" går först från 30 minuter före `startsAt` (Europe/Stockholm), för alla roller. Tidigare: 400 "Närvaron öppnar 30 minuter före start.". Stämmer (`TrainingAttendanceFreezeTest`, styrbar klocka: 31 min före 400; 30 min före, under passet och vid 6-timmarsgränsen 200).
- Automatisk frysning vid första läsning eller skrivning när nu (Europe/Stockholm) är mer än 6 timmar efter `endsAt`. Bara sparade rader följer med, omarkerade läggs inte till. Inställda träningar fryses inte automatiskt.
- Fryst lista: markera närvaro ger 400. Spelare som slutat ligger kvar, nya spelare syns inte. Ändrad tid låser inte upp.
- `attendanceLockedAt` (`null` = öppen) finns i `TrainingResponse` och `MyTrainingResponse`.

### Matcher

`x-roles` för personalens URL:er: ADMIN, CHAIRMAN och COACH. `x-scope`: ADMIN och CHAIRMAN alla lag. COACH bara lag i `team_coaches`. PLAYER och PARENT: 403 på de URL:erna.
Det gäller lista, hämta, skapa, ändra, sätta resultat och tömma resultat.

`PUT /api/matches/{id}` (issue #127) ändrar motståndare, avspark, plats och hemma/borta. Laget kan inte bytas. ADMIN, CHAIRMAN och COACH för eget lag 200. COACH för annat lag, PLAYER och PARENT 403. Anonym 401. Testerna ligger i `MatchAccessTest`.

`PUT /api/matches/{id}/result` med båda målen `null` tömmer resultatet. Bara ett mål satt ger 400. Samma roller och lag som får sätta resultatet får tömma det. En COACH från ett annat lag får 403 och resultatet ligger kvar.

En COACH som byter match-id till ett annat lag får 403. Samma 403 när id inte finns, så svaret inte säger att matchen finns. ADMIN och CHAIRMAN får 404 "Match not found" när id saknas.

`GET /api/my/matches`: PLAYER bara sitt lag. PARENT måste skicka sitt eget barn. Ingen e-post, ingen telefon, inget `createdByUserId`.

`PUT /api/matches/{id}/cancellation` (issue #133) sätter CANCELLED och en valfri orsak. Raden raderas inte. Samma URL med `cancelled=false` aktiverar matchen igen: SCHEDULED och tom orsak. Samma roller och lag som när en match ändras: ADMIN, CHAIRMAN och COACH för eget lag 200. COACH för annat lag, PLAYER och PARENT 403. Anonym 401. Okänt id: ADMIN 404, COACH 403.
Medan matchen är inställd ger närvaro, "Klar" och resultat 400 "This match is cancelled". Den går fortfarande att ändra och fryses inte automatiskt. `status` och `cancelReason` finns i `MatchResponse` och `MyMatchResponse`. Stämmer (`MatchCancelAccessTest`).

Kod idag: stämmer. Anonymt anrop är 401.

#### Närvaro och frysta listor för matcher (issue #67, ADR 0010)

| Anrop | ADMIN | CHAIRMAN | COACH eget lag | COACH annat lag | PLAYER | PARENT | Anonym | Kod idag |
|---|---|---|---|---|---|---|---|---|
| `GET /api/matches/{id}/attendance` | 200 | 200 | 200 | 403 | 403 | 403 | 401 | Stämmer |
| `PUT /api/matches/{id}/attendance/{playerId}` | 200 | 200 | 200 | 403 | 403 | 403 | 401 | Stämmer. Inställd match 400 |
| `PUT /api/matches/{id}/attendance/lock` ("Klar") | 200 | 200 | 200 | 403 | 403 | 403 | 401 | Stämmer. Inställd match 400 |

- Okänt match-id: ADMIN och CHAIRMAN 404, COACH 403 (samma som matchens andra anrop).
- Öppen lista är levande: alla aktiva PLAYER i laget just nu, med sparad status eller `null`. Markera en spelare som inte står på listan ger 400. Raden skapas första gången spelaren markeras.
- "Klar" kräver att alla på listan är markerade, annars 400 "All players must be marked before the attendance list can be frozen". Lag utan spelare kan frysas. Redan fryst: 200 och inget ändras.
- Närvarofönster (issue #124): markera och "Klar" går först från 30 minuter före `kickoffAt` (Europe/Stockholm), för alla roller. Tidigare: 400 "Närvaron öppnar 30 minuter före start.". Stämmer (`MatchAttendanceFreezeTest`: 31 min före 400; 30 min före, under matchen och vid 8-timmarsgränsen 200).
- Automatisk frysning när nu (Europe/Stockholm) är mer än 8 timmar efter `kickoffAt` (matcher saknar sluttid: cirka 2 timmars match + 6 timmar). Sker vid anrop på en enskild match, lagets matchlista och `GET /api/my/matches`. Bara sparade rader följer med.
- Fryst lista: visar exakt de sparade raderna. Markera ger 400 "The attendance list for this match is frozen and can no longer be changed".
- `attendanceLockedAt` (`null` = öppen) finns i `MatchResponse` och `MyMatchResponse`.

### Starttid som redan passerat (issue #115)

| Anrop med passerad starttid | ADMIN | CHAIRMAN | COACH eget lag | Kod idag |
|---|---|---|---|---|
| `POST /api/trainings` | 201 | 400 | 400 | Stämmer |
| `PUT /api/trainings/{id}` med ny `startsAt` | 200 | 400 | 400 | Stämmer |
| `PUT /api/trainings/{id}` med samma `startsAt` (bara ny plats) | 200 | 200 | 200 | Stämmer |
| `POST /api/matches` | 201 | 400 | 400 | Stämmer |
| `PUT /api/matches/{id}` med ny `kickoffAt` | 200 | 400 | 400 | Stämmer (`MatchAccessTest`) |

- "Passerad" betyder före nu i svensk tid (Europe/Stockholm), både datum och klockslag.
- 400-texten är "Starttiden har redan passerat. Välj en tid som inte har varit."
- Testerna ligger i `ActivityStartInPastTest`.

### Mitt schema

| Anrop | Mål | Kod idag |
|---|---|---|
| `GET /api/my/teams` | ADMIN och CHAIRMAN alla lag. COACH bara sina. Övriga 403 (#240) | Stämmer |
| `GET /api/my/children` | PARENT, bara egna aktiva barn, namn och lag. Ingen e-post, ingen telefon. Övriga 403 | Stämmer |
| `GET /api/my/trainings` | PLAYER bara sig själv (childId är 403). PARENT måste skicka sitt eget barn (annat barn eller okänt id 403, saknad childId 400; beslut #244). Ingen e-post. `trainingStatus` visar CANCELLED när träningen är inställd | Stämmer |
| `GET /api/my/matches` | Samma personregler som träningarna. Motståndare, tid, plats, hemma/borta och resultat. Ingen e-post | Stämmer |
| `GET /api/my/trainings/{id}` | PLAYER bara en träning i det egna laget (childId är 403). Träning i annat lag och okänt id ger samma 403 "Du kan bara öppna aktiviteter i ditt eget lag." (#260). ADMIN, CHAIRMAN och COACH 403, anonym 401. PARENT bara för eget barn: utan childId 400, annat eller okänt barn 403, aktivitet i ett annat lag än barnets samma 403 som ovan (#262) | Stämmer (`MyTrainingDetailAccessTest`) |
| `GET /api/my/matches/{id}` | PLAYER bara en match i det egna laget (childId är 403), med resultat när det finns. Match i annat lag och okänt id ger samma 403 "Du kan bara öppna aktiviteter i ditt eget lag." (#261). ADMIN, CHAIRMAN och COACH 403, anonym 401. PARENT bara för eget barn: utan childId 400, annat eller okänt barn 403, aktivitet i ett annat lag än barnets samma 403 som ovan (#262) | Stämmer (`MyMatchDetailAccessTest`) |
| `?when=upcoming\|past` på `GET /api/my/trainings`, `/api/my/matches`, `/api/trainings`, `/api/matches` | Filtret smalnar bara av listan. Samma lag- och personregler som utan filter (tränare för annat lag 403, annat barn 403). `upcoming` från midnatt idag (Europe/Stockholm), `past` före. Annat värde 400 | Stämmer (`ActivityWhenFilterTest`) |
| `GET /api/my/coaches` | PLAYER och PARENT, samma personregler som träningarna (saknad childId 400, annat eller okänt barn 403; beslut #244). Bara de aktiva tränarna i det egna (barnets) laget, med id, namn, e-post och telefon (ADR 0009). Inte andra lags tränare. ADMIN, CHAIRMAN och COACH 403 | Stämmer (`MyCoachesAccessTest`) |
| `POST /api/my/leave-requests` | PLAYER för sig själv (annat `playerUserId` 403). PARENT för eget aktivt barn (`playerUserId` krävs, 400; annat eller okänt barn 403). Spelaren måste höra till aktivitetens lag (403). Exakt en av träning och match, orsak SICK/SCHOOL/FAMILY/INJURY/OTHER, OTHER kräver minst 5 tecken efter trim, inställd aktivitet, vid eller efter start och dubblett ger 400. Okänd aktivitet 404. Ny begäran är PENDING. ADMIN, CHAIRMAN och COACH 403, ANON 401 | Stämmer (`LeaveRequestAccessTest`) |
| `GET /api/my/leave-requests` | PLAYER bara sina egna (childId 403). PARENT måste skicka `childId` för ett eget barn (saknad childId 400, annat eller okänt barn 403; beslut #244). Orsaken (x-pii) syns aldrig för en annan förälder. ADMIN, CHAIRMAN och COACH 403, ANON 401 | Stämmer (`LeaveRequestAccessTest`) |
| `DELETE /api/my/leave-requests/{id}` | PLAYER egen, PARENT eget barns begäran, bara PENDING (besvarad 400). Någon annans eller okänt id 404. ADMIN, CHAIRMAN och COACH 403, ANON 401 | Stämmer (`LeaveRequestAccessTest`) |

#### Personalen svarar på ledighet (issue #213)

| Anrop | ADMIN | CHAIRMAN | COACH eget lag | COACH annat lag | PLAYER | PARENT | Anonym | Kod idag |
|---|---|---|---|---|---|---|---|---|
| `GET /api/leave-requests` | 200 alla lag | 200 alla lag | 200 bara egna lag | 403 med annat `teamId` | 403 | 403 | 401 | Stämmer (`LeaveRequestDecisionAccessTest`) |
| `POST /api/leave-requests/{id}/approve` | 200 | 200 | 200 | 403 | 403 | 403 | 401 | Stämmer (`LeaveRequestDecisionAccessTest`) |
| `POST /api/leave-requests/{id}/deny` | 200 | 200 | 200 | 403 | 403 | 403 | 401 | Stämmer (`LeaveRequestDecisionAccessTest`) |

- Listan: senast först, filter `status` (okänt värde 400) och `teamId`. Orsaken (x-pii) syns inte för en tränare i ett annat lag.
- Bara `PENDING` kan besvaras, annars 400. Okänt id 404. Svaret sparar `decidedByUserId` och `decidedAt`.
- Godkänn sätter spelarens närvaro till `EXCUSED` på träningen eller matchen (raden skapas om den saknas), även före närvarofönstret. Låst lista ger 400 och begäran förblir `PENDING`.
- Neka sparar den valfria kommentaren i `coachNote` och rör inte närvaron.
- Efter godkänd ledighet ger `PUT .../attendance/{playerId}` med annan status än `EXCUSED` 400, så `EXCUSED` ligger kvar. `EXCUSED` igen ger 200.

#### Sparade platser (issue #217)

En lista för hela klubben. Ingen lagbegränsning, så alla tränare ser och ändrar samma lista.

| Anrop | ADMIN | CHAIRMAN | COACH | PLAYER | PARENT | Anonym | Kod idag |
|---|---|---|---|---|---|---|---|
| `GET /api/saved-venues` | 200 | 200 | 200, även platser som en annan tränare lagt till | 403 | 403 | 401 | Stämmer (`SavedVenueAccessTest`) |
| `POST /api/saved-venues` | 201 | 201 | 201 | 403 | 403 | 401 | Stämmer (`SavedVenueAccessTest`) |
| `DELETE /api/saved-venues/{id}` | 204 | 204 | 204, även en annan tränares plats | 403 | 403 | 401 | Stämmer (`SavedVenueAccessTest`) |

- Namnet krävs och trimmas (saknas eller tomt 400). Det är unikt utan skillnad på stora och små bokstäver; dubblett ger 400 med "Det finns redan en sparad plats med det namnet.". Adressen är valfri, tom blir `null`.
- Listan är sorterad på namn. Okänt id vid borttagning 404.
- Att ta bort en sparad plats ändrar inte träningar eller matcher. De har platsen som egen text.

### Planerade publika anrop

`GET /api/public/teams`, `GET /api/public/matches/upcoming`, `GET /api/public/matches/history` är öppna utan token. Ingen spelardata, ingen e-post och ingen telefon (ADR 0007). Den gamla truppen `GET /api/public/teams/{id}/players` är borttagen och ger 404. `PublicLeakTest` seedar en spelare med unika värden och anropar alla publika GET-endpoints som Spring känner till.

`GET /api/public/teams/{id}/trainings` och `GET /api/public/teams/{id}/coaches` är kvar som planerade. De har ingen handler, så svaret är 404, inte en lista.

POST, PUT och DELETE under `/api/public` får 401 utan token, och 405 när någon är inloggad men metoden inte finns.

### Anonymt anrop

Varje operation i `docs/api/openapi.yaml` utom `POST /api/auth/login` och `GET /api/public/**` ska ge 401 utan token. Login med fel lösenord, okänd e-post eller inaktivt konto är 401 med texten "Invalid email or password" (S1-9). Saknad e-post eller lösenord är 400. `AnonymousAccessTest` läser filen och hoppar över de publika GET-anropen. Övriga nya paths kommer med av sig själv.

### Trasig token

Mot en skyddad URL. Förväntan: 401 och body exakt `{"message":"Login required"}`. Ingen stacktrace, ingen telefon, ingen e-post.

| Fall | Kod idag |
|---|---|
| Utgången token | 401 |
| Ändrad payload, samma signatur (höjd roll eller annat userId) | 401 |
| Annan signeringsnyckel | 401 |
| `alg: none` | 401 |
| Token för ett userId som inte finns | 401 |
| Skräpformat | 401 |
| Prefix som inte är `Bearer` | 401 |

Nyckeln i testerna är testprofilens `app.jwt.secret`, plus en uppenbart påhittad andra nyckel. Inga riktiga hemligheter.

### IDOR (byte av id)

| Byte | Mål | Kod idag |
|---|---|---|
| Spelare byter `users/{id}` till en annan person eller ett okänt id | 403, så svaret inte säger om id:t finns | Stämmer |
| Förälder byter `childId` till ett annat barn | 403 | Stämmer |
| Förälder byter `childId` till ett id som inte finns | 403, samma som ett annat barn (beslut #244) | Stämmer |
| Tränare byter `teamId` på träningar till ett annat lag eller ett okänt lag | 403, även när laget inte finns | Stämmer |
| Tränare byter tränings-id till ett annat lag | 403 | Stämmer |
| Tränare byter tränings-id till ett id som inte finns | 404 för alla, kontraktet skiljer på saknad rad | Stämmer |
| Tränare byter match-id till ett annat lag | 403 | Stämmer |
| Tränare byter match-id till ett id som inte finns | 403, samma text som ett annat lag | Stämmer |
| Ordförande öppnar en match i vilket lag som helst | 200 | Stämmer |
| Tränare byter lag-id på spelarlistan | 403, ingen föräldratelefon | 403. Taggen `known-gap` är borta. **S1-10** |
| Tränare byter user-id till en spelare i ett annat lag | 403 | 403. Taggen `known-gap` är borta. **S1-10** |
| Ordförande öppnar en träning i vilket lag som helst | 200 | Stämmer (S1-11) |

### Inaktiv rad

Beslut (F3, Arkitekten): `GET /api/users/{id}` på en inaktiv användare är **404 "User not found" för ADMIN och CHAIRMAN**. PLAYER, PARENT och COACH får **403**, samma svar som för ett id som saknas, även när de skulle få se raden om den var aktiv. En redan utfärdad token för det inaktiva kontot är 401 (det stämmer, S1-4). S1-13 sa 404 för alla roller. De tester som krävde 404 för de tre rollerna är ändrade, för de strider mot F3.

### Ändra och mjukradera ett id som saknas

Beslut (F8): en tränare får 403 både när id saknas och när spelaren ligger i ett annat lag, på `PUT /api/users/{id}/player` och `DELETE /api/users/{id}`. ADMIN och CHAIRMAN får fortfarande 404 när id saknas.

## Vad som läcker idag, per roll

**ADMIN.** Ser klubbens persondata, och det ska en admin. `GET /api/users/{id}` på en inaktiv spelare är 404 "User not found" (S1-13). Sök på ett nummer som inte finns säger "User not found" och upprepar inte numret (S1-12).

**CHAIRMAN.** Får skapa lag, koppla tränare, sköta spelare och markera träning i alla lag. En inaktiv rad är 404 "User not found", samma som för admin (S1-13).

**COACH, eget lag.** Får förälderns telefon på den egna laglistan, och det ska de. `GET /api/users` är 403. Sök ger bara träffar i egna lag (S1-10).

**COACH, annat lag.** `GET /api/users/{id}`, lagets spelare och lagets tränare svarar 403 (S1-10). Skapa, ändra och mjukradera i det andra laget är 403 (S1-3). Ett id som saknas är samma 403 på ändra och mjukradera (F8). Träningar med ett annat lag-id är 403, även om laget inte finns.

**PLAYER.** Katalog, sök och andras id är 403. Eget schema läcker inte förälderns telefon. Den egna användarraden döljer `parentName`, `parentEmail` och `parentMobilePhoneNumber` (F6, beslut c). En inaktiv rad ger samma 403 som ett saknat id (F3). `/api/my/coaches` visar namn, e-post och telefon till de aktiva tränarna i det egna laget, inga andra (ADR 0009). `/api/teams/{id}/coaches` är fortfarande 403. `GET /api/my/trainings/{id}` öppnar bara en träning i det egna laget; annat lag och okänt id ger samma 403, och `GET /api/trainings/{id}` är fortfarande 403 (#260). Samma sak gäller matcher: `GET /api/my/matches/{id}` öppnar bara en match i det egna laget och `GET /api/matches/{id}` är fortfarande 403 (#261).

**PARENT, eget barn.** `/api/my` visar bara det egna barnet, utan e-post och telefon. Undantaget är `/api/my/coaches`, som visar namn, e-post och telefon till de aktiva tränarna i barnets lag (ADR 0009). Katalogen och `/api/teams/{id}/coaches` är 403. `GET /api/my/trainings/{id}` och `GET /api/my/matches/{id}` öppnar bara en aktivitet i det valda barnets lag; utan `childId` blir det 400, ett barn som inte är förälderns 403 (#262).

**PARENT, annat barn.** `childId` för det andra barnet är 403. Ett id som inte finns är också 403 (beslut #244). Saknad `childId` är 400 på schemat, Mina tränare och ledighetslistan. Laglistan är 403.

**Inaktiv spelare.** Login är 401 med samma text som fel lösenord, `Invalid email or password` (S1-9). En redan utfärdad token stoppas av filtret (S1-4). `GET /api/users/{id}` är 404 "User not found" för ADMIN och CHAIRMAN, och 403 för PLAYER, PARENT och COACH (F3). Listor och sök tar inte med raden.

**Anonym och trasig token.** Skyddade URL:er är 401 utan persondata i svaret. `GET /api/public/**` är öppet och innehåller inte e-post eller telefon.
