# FC Växjö app

A mobile app where a children's football club keeps track of teams, activities, attendance and leave.
The glossary decides which words we use. Each term is written as **English / Svenska**: the English word is the name in code, on GitHub and in the docs, and the Swedish word is the one users see in the app.
Under _Avoid_, the English words to avoid come first and the Swedish ones follow in `(sv: …)`.

## Language

### People and roles

**Player / Spelare**:
A child who belongs to a team and takes part in the team's activities.
_Avoid_: member, child, kid (sv: medlem, barn)

**Parent / Förälder**:
An adult who is linked to one or more players and sees and acts on their behalf.
_Avoid_: guardian, custodian (sv: målsman, vårdnadshavare)

**Coach / Tränare**:
An adult who leads one or more teams and runs the team's activities, attendance and leave.
_Avoid_: trainer, leader, manager (sv: ledare, coach)

**Chairman / Ordförande**:
The club's chairman, who sees and runs every team but cannot appoint an admin or a chairman.

**Admin / Admin**:
The person with full rights in the club, over every team and user.
_Avoid_: administrator, superuser (sv: administratör)

**User / Användare**:
A person with an account in the app, whatever their role.
_Avoid_: account, member (sv: konto). The account is the login; the user is the person.

### Teams and activities

**Team / Lag**:
A group of players with one or more coaches, for example "P2015 Röd".
_Avoid_: squad, group (sv: trupp, grupp)

**Activity / Aktivitet**:
Something the team does at a set time and place. An activity is either a training or a match.
_Avoid_: event, session (sv: event, händelse, pass)

**Training / Träning**:
An activity where the team practises, with a start time and an end time.
_Avoid_: practice, session (sv: pass, träningspass)

**Training series / Träningsserie**:
Several trainings created at once that repeat every week.
_Avoid_: recurring training, repetition (sv: återkommande träning, upprepning)

**Match / Match**:
An activity where the team plays against an opponent, at home or away.

**Opponent / Motståndare**:
The team we play in a match. It is only a name the coach types, not a team in the app.
_Avoid_: opposing team, away team (sv: motståndarlag, bortalag)

**Home, Away / Hemma, Borta**:
Whether the match is played on our pitch or the opponent's.

**Venue / Plats**:
Where an activity takes place, for example "Kronobergsvallen 1" or an address.
_Avoid_: arena, pitch, location (sv: arena, plan, ställe)

**Saved venue / Sparad plats**:
A venue in the club's shared list, so that coaches can pick it instead of typing it.
_Avoid_: favourite venue, default venue (sv: favoritplats, förvald plats)

**Cancelled / Inställd**:
An activity that will not happen but stays in the schedule with a reason.
_Avoid_: called off, deleted (sv: avbokad, borttagen)

**Upcoming, Past / Kommande, Tidigare**:
An activity is upcoming until it has started, and past after that.
_Avoid_: future, old, history (sv: framtida, gammal, historik)

### Attendance and leave

**Attendance / Närvaro**:
The coach's record of which players took part in an activity.
_Avoid_: sign-up, response, call-up (sv: anmälan, svar, kallelse)

**Expected / Förväntas komma**:
The starting point for every player in the team at every activity. The player is never asked and confirms nothing.
_Avoid_: signed up, coming, confirmed (sv: anmäld, kommer, bekräftad, "du är med")

**Present, Absent / Närvarande, Frånvarande**:
What the coach records for a player at an activity: took part or did not take part.

**Excused / Ursäktad**:
A player who has an approved leave request for the activity.
_Avoid_: on leave, reported absent (sv: ledig, anmäld frånvaro)

**Locked attendance / Låst närvaro**:
An attendance list that is finished and can no longer be changed.
_Avoid_: frozen, closed (sv: fryst, stängd)

**Leave request / Ledighetsbegäran**:
A player's or parent's request to the coach to skip an upcoming activity, with a reason. It can only be sent before the activity has started.
_Avoid_: absence report, cancellation, leave application (sv: frånvaroanmälan, avanmälan, ledighetsansökan)

**Reason / Orsak**:
Why the player asks for leave: sick, school or exam, family or travel, injury, or other with their own text.
_Avoid_: cause, excuse (sv: anledning, skäl, ursäkt)

**Pending / Väntar på svar**:
A leave request the coach has not answered yet. The player can withdraw it.
_Avoid_: unhandled, open (sv: obehandlad, öppen)

**Approved, Denied / Godkänd, Nekad**:
The coach's answer to a leave request. When denying, the coach can leave a comment.
_Avoid_: granted, rejected, accepted (sv: beviljad, avslagen, accepterad)

### Parts of the app

**Start page / Startsida**:
The first screen after logging in. It shows an ongoing activity first, then the next activity and the coming week.
_Avoid_: home, home screen, hub, dashboard (sv: hem, hubb, dashboard). "Home" means a home match, see Home, Away.

**Ongoing activity / Pågående aktivitet**:
An activity that has started but not ended. It is at the top of the start page, marked "Pågår nu". For a coach it stays there after it has ended, until attendance (and a match's result) is saved, but not past midnight.
_Avoid_: current, active, live (sv: aktuell, aktiv, live)

**Next activity / Nästa aktivitet**:
The upcoming activity closest in time. It is at the top of the start page when no activity is ongoing.

**Coming week / Kommande vecka**:
The activities in the seven days after the next activity. "Visa fler" adds seven more days.

**Menu / Meny**:
The list that opens from the button at the top left and leads to the app's other pages. What it holds depends on the role.
_Avoid_: side menu, drawer, hamburger menu, tabs (sv: sidomeny, drawer, hamburgermeny, flikar)

**Profile menu / Profilmeny**:
The list that opens from the initials at the top right. It shows who is logged in and offers changing the password and logging out.
_Avoid_: account, settings (sv: konto, Mer, inställningar)

**Guide / Guide**:
A form that asks one question at a time, for example creating a new training or a new match.
_Avoid_: wizard, form, stepper (sv: wizard, formulär, steg-för-steg)
