[Português](ideas.pt-BR.md)

# Ideas to decide on

Features that came up while building. **Nothing here is approved.** Mark the decision in the last column.

| Idea | Why it would help | Effort | Decision |
|---|---|---|---|
| Access keys in the database, with a screen to create and revoke | Revoke without a restart; in the design and not done yet | Medium | |
| Expiry date for old routes and requests | Routes hold coordinates, which are personal data | Small | |
| Search an address by name | Type a place instead of clicking on the map | Medium | |
| Turn-by-turn instructions | Helps drivers and shows well; GraphHopper can already produce them | Small | |
| Alternative routes between two points | Compare options, not only solvers | Small | |
| Best order of the stops | Useful for deliveries; outside the current scope | Large | |
| Area reachable in N minutes (isochrone) | Strong visual and useful to plan coverage | Medium | |
| Solvers side by side in a table and chart | Shows the value of having several solvers | Small | |
| Link to share a route | Makes it easy to show a result | Small | |
| Own server for map images | The public OpenStreetMap server is not for heavy use | Medium | |
| HTTPS and a public address | Required before exposing to the internet | Medium | |
| Automatic checks on every push (CI) | Stops an error from reaching the repository | Small |Done |
| Alerts sent by e-mail or message | Today alerts only show in Prometheus | Small | |
| Database notifies request changes (LISTEN/NOTIFY) | Following a job and the queue stop polling | Medium | |
| Keep named zones on the server, shared by the same source | Today they stay only in the browser | Medium | |
| Edit the corners of a zone and draw a circular zone | Adjust without drawing again | Small | |
| Zone that only adds cost (avoid if possible) instead of forbidding | Does not fail when there is no other way | Small | |
| Zones that apply on certain days and hours | Traffic rotation and truck restrictions downtown | Medium | |
| Import zones from a GeoJSON file | Bring areas that exist in other systems | Small | |
| Export and delete all recordings at once | Serves requests about personal data | Small | |
| Match a recording again after a map update | Recovers failed ones without importing again | Small | |
| Set the matching tolerance from the accuracy in the file | Better matching for very good or very poor devices | Medium | |
| A piece with no recording uses the average of similar ones (same kind of street) | Reduces the error where nobody passed | Medium | |
| Publish speeds automatically from time to time | Today it is a button | Small | |
| Show on the map the pieces with learned speed, by color | Shows where there is data and where the map is wrong | Medium | |
| A second solver reading the map on its own (OSRM or osm2pgrouting) | Compares different readings of the map, not only two computations over the same one | Medium | |
| The app sends the trip straight to the system, without a file | Fewer steps; needs the key stored on the phone and HTTPS | Medium | |
| The recording shown on the lock screen and Dynamic Island (*Live Activity*) | The person sees it is recording, and for how long, without opening the app | Medium | |
| A layered app icon (Apple's Icon Composer tool) | Fits the current iOS look better | Small | |
| Consider length, load per axle and dangerous goods | More truck restrictions respected; changes the graph and the map has little data | Medium | |
| Warn when a route runs along streets with no recorded limit | The person does not rely too much on an incomplete map | Medium | |
| Make the number of connections of the pgRouting solver configurable (4 today) and measure | May raise how many routes a second it serves | Small |Done |
