## v1.16 — Licht / Ton / Live: Anzeige stimmt mit dem Tracker überein

_Veröffentlicht: 25. Dezember 2026_

### Fix: Schalter stand auf „an“, obwohl am Tracker nichts passierte
- Tractive nimmt einen Befehl zunächst nur an. Bis der Tracker ihn bestätigt, steht am Schalter jetzt „wartet auf Tracker…“.
- **Energiesparzone** (typisch: zu Hause): Dort führt der Tracker Licht, Ton und Live-Tracking nicht über das Internet aus. Die App weist jetzt darauf hin. Schalten geht dort weiterhin nur in der Nähe per Bluetooth mit der Tractive-App.

### Weitere Fixes
- Live-Tracking wurde als „aus“ angezeigt, wenn Tractive die Restzeit 0 meldete.
- Beim Start mit abgelaufener Anmeldung fehlten Tiere und Schalter bis „Erneut laden“.

### Installation
```
adb install -r tractive-watch.apk
```
(Von v1.14 oder v1.15 aus direkt als Update, gleiche Signatur.)
