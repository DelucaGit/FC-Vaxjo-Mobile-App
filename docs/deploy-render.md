# Driftsättning på Render + Neon (#158)

API:et körs på **Render** (Frankfurt) mot **Neon** (gratis PostgreSQL, Frankfurt). Beslutet står i ADR 0011. Imagen byggs av Render från `API/Dockerfile` (se `docs/docker.md`). Konfigurationen finns i `render.yaml` i repo-roten.

Priser och gratisgränser ändras. Kontrollera dem på render.com och neon.com innan du betalar.

**Testfas på Render Free.** Tills appen lanseras kör vi `plan: free` i `render.yaml`. Tjänsten somnar efter 15 minuter utan trafik och väckningen tar enligt Render cirka en minut (användare rapporterar 30 sekunder till 2,5 minuter). Neon vaknar på under en sekund. Inför lanseringen: byt till `plan: starter` i `render.yaml` (alltid igång, cirka 7 USD/månad) och ändra planen på tjänsten i Render.

## Det du gör (människa)

1. **Neon:** skapa konto och ett projekt, region AWS `eu-central-1` (Frankfurt). Kopiera den **direkta** anslutningen (utan `-pooler` i adressen). Du behöver databasnamn, användare, lösenord och adress.
2. **Render:** skapa konto, välj Blueprint och peka på GitHub-repot. Render läser `render.yaml`. Fyll i hemligheterna när Render frågar:

   | Variabel | Värde |
   | --- | --- |
   | `DB_URL` | `jdbc:postgresql://<neon-adress>/<databas>?sslmode=require` (adressen utan `-pooler`) |
   | `DB_USERNAME` | Neons användare |
   | `DB_PASSWORD` | Neons lösenord |
   | `JWT_SECRET` | minst 32 byte, slumpad (se `API/.env.example`) |
   | `BOOTSTRAP_ADMIN_PASSWORD` | tillfälligt lösenord till första admin |

   Render frågar bara vid första skapandet. Ändra senare under Environment i Render.
3. **Expo/EAS:** skapa konto vid behov, logga in med `npx eas-cli login` och bygg APK:n (nedan).
4. Installera APK:n på ordförandens telefon.

## Appens adress

`UI/eas.json` sätter `EXPO_PUBLIC_API_URL` för bygget `pilot`. Rätta adressen till den som Render faktiskt ger tjänsten (visas på tjänstens sida, slutar på `.onrender.com`) och lägg till `/api`. Vid daglig utveckling är variabeln inte satt, så de lokala adresserna i `UI/src/api/config.ts` gäller som förut.

```bash
cd UI
npx eas-cli build --platform android --profile pilot
```

`UI/app.json` har `usesCleartextTraffic: true` så att telefonen kan nå din dator över http under utveckling. Mot Render används https. Överväg att stänga av den inför piloten.

## Backup med pg_dump

Neons gratisplan sparar bara en kort historik (cirka 6 timmar) och tar inga schemalagda backuper. Ta därför en egen backup före varje deploy och minst en gång i veckan. Det kräver PostgreSQL-verktygen (`pg_dump`, `pg_restore`) på din dator.

Använd den **direkta** adressen, inte `-pooler`:

```bash
pg_dump -Fc -v -d "postgresql://ANVANDARE:LOSENORD@EP-ADRESS/DATABAS?sslmode=require" -f fcvaxjo-$(date +%F).dump
```

Backupfilen innehåller personuppgifter. Spara den krypterat och aldrig i git (`*.dump` ligger i `.gitignore`).

Prova återställning mot en tom lokal databas:

```bash
createdb fcvaxjo_restore
pg_restore -v -d fcvaxjo_restore fcvaxjo-2026-12-01.dump
```

## Kontrollera efter första deployen

Inloggningsspärren (ADR 0008) behöver telefonens riktiga IP. Vilken header Render sätter är **inte kontrollerad**: dokumentationen gick inte att läsa vid planeringen. Tills det är kontrollerat gäller reservläget: spärren går på e-postadressen ensam (5 fel) och API:et loggar en varning en gång i timmen.

- [ ] `https://<tjänsten>.onrender.com/api/public/health` svarar `{"status":"UP"}`.
- [ ] Loggen visar att API:et startat med profilen `prod` och att Neon svarar.
- [ ] Ordföranden loggar in med APK:n och byter lösenord.
- [ ] Kontrollera vilken adress servern ser vid inloggning, från 4G och från wifi. Följ stegen i nästa avsnitt.
- [ ] `curl` mot login med falsk `X-Real-IP` och `X-Forwarded-For`: spärren ska följa din riktiga IP, inte headern.
- [ ] Ta en backup och prova återställningen lokalt.
- [ ] Kolla Neons förbrukning av compute-timmar efter första veckan. Gratisgränsen ska räcka.
- [ ] Neon pausar efter 5 minuter utan användning. Första anropet efteråt kan ta en stund. Kontrollera att appen klarar det.

## Kontrollera adressen vid inloggning (tillfälligt, #311)

API:et skriver en rad i loggen vid varje inloggningsförsök. Raden visar bara förkortade adresser och ingen e-post. Den tas bort i #159.

1. Öppna tjänsten i Render och välj **Logs**. Sök på `Login address check`.
2. Stäng av wifi på telefonen så att den går på 4G. Sök på "what is my ip" i telefonens webbläsare och kom ihåg början av adressen. Logga sedan ut ur appen och in igen. Notera klockslaget.
3. Slå på wifi och gör samma sak igen.
4. Hitta de två raderna i loggen med hjälp av klockslagen. En rad ser ut så här:

   ```
   Login address check: address=203.0.113.0/24 internal=false headers=[X-Forwarded-For: 203.0.113.0/24 10.0.0.0/24]
   ```

   - `address` är den förkortade adress som servern ser. För IPv4 är de tre första talen kvar, för IPv6 de tre första grupperna.
   - `internal=true` betyder att servern ser en intern adress (Renders proxy), inte telefonens.
   - `headers` visar vilka av `X-Real-IP`, `True-Client-IP`, `CF-Connecting-IP` och `X-Forwarded-For` som kom med. `unknown` betyder att värdet inte gick att läsa som en adress.

5. Tolka raderna:

   | Du ser | Det betyder |
   | --- | --- |
   | `internal=false` båda gångerna, och `address` stämmer med början av telefonens adress både på 4G och på wifi | Inställningen fungerar. Ändra inget. |
   | `internal=true` båda gångerna | Fel header. Leta i `headers` efter en header som stämmer med telefonens adress båda gångerna. Den är kandidaten i #159. |
   | `internal=false`, men `address` stämmer inte med telefonens adress | Servern ser troligen en annan proxy. Leta i `headers` på samma sätt. |
   | Något annat, till exempel olika svar på 4G och wifi | Gör om testet. Blir det likadant, skriv det i #311. |

   Webbsidan kan visa en IPv6-adress medan loggen visar en IPv4-adress, eller tvärtom. Då går de inte att jämföra. Välj en sida som visar båda.

   `X-Real-IP` syns normalt inte i `headers` när servern har använt den, eftersom Tomcat då tar bort den. Att den saknas betyder alltså inte att Render inte skickar den.

6. Skriv resultatet i en kommentar på #311: `internal` för 4G och wifi, om adressen stämde och vilken header som stämde. Skriv **ingen** IP-adress, inte ens förkortad.

Behöver headern bytas görs det i #159: `server.tomcat.remoteip.remote-ip-header` i `application-prod.properties`, och ADR 0008 uppdateras.
