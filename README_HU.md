# Online Aukciós Platform — Backend API

Ez egy AI fordítása az angol Readme-nek. Elolvastam és szerkesztettem, tartalmilag rendben van, de a szakszavak magyar fordításában nem vagyok biztos, csak angolul ismerem őket. Ha valami nem egyértelmű, javaslom az [angol README](README.md) olvasását.

---

Backend oldali REST és WebSocket (STOMP) API egy online aukciós platformhoz, Kotlin és Spring Boot alapokon. A fókusz a párhuzamosság-biztos működés, a holtpontmentes egyenlegkezelés, a tranzakciós valós idejű értesítések és a szerepköralapú biztonság.

---

## Főbb funkciók és mérnöki megoldások

* Párhuzamosság-biztos licitálás és holtpontmentes letétkezelés 
  * Minden olyan írási művelet, amely egy aukciót vagy felhasználói egyenleget módosít (`placeBid`, `closeAuction`, `cancelAuction`, `deleteAuction`, `deleteBid`, `deposit`), pesszimista írási zárat (`PESSIMISTIC_WRITE`) használ.
  * Determinisztikus zárolási sorrend: A tranzakciók minden esetben először az `Auction` sort zárolják, majd az érintett `User` sorokat növekvő `UUID` sorrendben, megelőzve ezzel a körkörös várakozásból adódó holtpontokat.
  * Licit leadásakor az összeg zárolásra kerül, túllicitálás esetén (vagy ha az aukció a minimálár alatt zárul, illetve admin törli) automatikusan visszatérítésre kerül, sikeres lezáráskor pedig jóváíródik az eladónál.
  * Az entitások `@Version` mezővel is rendelkeznek, hogy az optimista zárolási ütközésekre `409 Conflict`-t válaszolhason egy globális hibakezelő.
* Tranzakciós valós idejű frissítések (WebSocket / STOMP)
  * Az élő licitfrissítések és az aukció lezárásáról szóló események a Spring `ApplicationEventPublisher` mechanizmusán keresztül kerülnek publikálásra, és kizárólag `@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)` figyelőkben (`BidEventListener`, `AuctionEventListener`) kerülnek kiküldésre. Így a feliratkozók nem kapnak fantom eseményeket visszagörgetett tranzakciókból.
* Automatizált aukciós életciklus
  * Az `AuctionCloserScheduler` rendszeres időközönként ellenőrzi a lejárt `ACTIVE` státuszú aukciókat (alapértelmezetten 5 másodpercenként, az `auction.scheduler.close-interval-ms` paraméterrel konfigurálható), és mindegyiket különálló, izolált `Propagation.REQUIRES_NEW` tranzakcióban zárja le, így egyetlen hiba nem blokkolhatja a többi aukció lezárását.
* Biztonság és adatvédelem
  * Állapotmentes JWT hitelesítés mind a HTTP kéréseknél (`JwtAuthenticationFilter`), mind a STOMP `CONNECT` kereteknél (`AuthChannelInterceptor`).
  * Szerepköralapú hozzáférés-vezérlés (`ROLE_USER`, `ROLE_ADMIN`) az `@EnableMethodSecurity` segítségével.
  * A fiókok deaktiválása azonnal érvénybe lép a HTTP végpontokon, a bejelentkezésnél és az új WebSocket kapcsolatoknál egyaránt.
* Strukturált hibakezelés
  * Rétegzett `@RestControllerAdvice` hibakezelők (`BiddingExceptionHandler`, `AuthExceptionHandler`, `AuctionExceptionHandler`, `GlobalExceptionHandler`) biztosítanak egységes `ErrorResponse` JSON válaszokat anélkül, hogy `500`-as hibák esetén belső stack trace-ek vagy nyers kivételüzenetek szivárognának ki.

---

## Technológiai stack

* Nyelv és keretrendszer: Kotlin, Spring Boot (Web, Security, Data JPA, Validation, WebSocket)
* Adatbázis: PostgreSQL 16 (Docker Compose segítségével)
* Hitelesítés: JJWT (HMAC-SHA), BCrypt jelszóhash-elés
* Üzenetküldés: STOMP over SockJS
* Tesztelés: JUnit 5, Spring `@SpringBootTest` (`RestTestClient` és `WebSocketStompClient`), Postman gyűjtemény (`springAuction.json`)

---

## Projektstruktúra

Funkcióalapú csomagszerkezet (package-by-feature) a `hu.bme.student.auction.auction_platform` csomag alatt:

```text
├── admin/      # Admin moderációs végpontok és szolgáltatás (felhasználó deaktiválás, aukció/licit törlés)
├── auction/    # Auction entitás, életciklus szolgáltatás, ütemező, AFTER_COMMIT eseményfigyelő, hibakezelő
├── bidding/    # Bid entitás, letétkezelő licit szolgáltatás, AFTER_COMMIT eseményfigyelő, hibakezelő
├── common/     # Közös ErrorResponse, BaseExceptionHandler, GlobalExceptionHandler, ResourceNotFoundException
├── config/     # SecurityConfig, WebSocketConfig, AuthChannelInterceptor, CORS/JWT beállítások, LocalDataSeeder
└── user/       # User entitás (UserDetails), JWT szűrő/szolgáltatás, hitelesítési és profil/befizetési végpontok
```

---

## Első lépések

### Előfeltételek

* JDK 21 (vagy 17+)
* Docker és Docker Compose

### 1. PostgreSQL indítása

```bash
docker compose up -d
```

Ez elindít egy PostgreSQL 16 konténert az `5432`-es porton (`auction_db` / `auction_user` / `auction_password`).

### 2. Alkalmazás futtatása

```bash
./gradlew bootRun
```

Az API a `http://localhost:8080` címen válik elérhetővé.

### Környezeti változók

Az `application.properties` fájlban megadott alapértelmezett értékek környezeti változókkal felülírhatók:

| Változó | Alapértelmezett érték | Leírás |
| :--- | :--- | :--- |
| `SPRING_DATASOURCE_URL` | `jdbc:postgresql://localhost:5432/auction_db` | PostgreSQL JDBC URL |
| `SPRING_DATASOURCE_USERNAME` | `auction_user` | Adatbázis felhasználónév |
| `SPRING_DATASOURCE_PASSWORD` | `auction_password` | Adatbázis jelszó |
| `JWT_SECRET` | *(helyi fejlesztői alapérték)* | Base64-kódolt HMAC-SHA titkos kulcs |
| `JWT_EXPIRATION_MS` | `86400000` | JWT érvényességi ideje milliszekundumban (24 óra) |
| `APP_CORS_ALLOWED_ORIGINS` | `http://localhost:*,http://127.0.0.1:*` | Vesszővel elválasztott engedélyezett origin minták |
| `SPRING_PROFILES_ACTIVE` | `local` | Aktív Spring profil (`local`/`dev` engedélyezi a tesztadatok betöltését) |

### Előre feltöltött helyi tesztfiókok (`local` / `dev` profilok)

Üres adatbázis esetén a `LocalDataSeeder` feltölt néhány minta aukciót, licitet és négy felhasználói fiókot (mindegyik jelszava: `Password123!`):

| E-mail | Szerepkör | Kezdő egyenleg |
| :--- | :--- | :--- |
| `seller@example.com` | `ROLE_USER` | `500.00` |
| `bob@example.com` | `ROLE_USER` | `2500.00` |
| `charlie@example.com` | `ROLE_USER` | `4000.00` |
| `admin@example.com` | `ROLE_ADMIN` | `0.00` |

---

## REST API referencia

Alap URL: `/api/v1`

### Hitelesítés

| Metódus | Végpont | Jogosultság | Leírás |
| :--- | :--- | :--- | :--- |
| `POST` | `/auth/register` | Publikus | Új `ROLE_USER` fiók regisztrálása és JWT token kiadása |
| `POST` | `/auth/login` | Publikus | Bejelentkezés e-mail címmel és jelszóval, JWT token kiadása |

### Felhasználók

| Metódus | Végpont | Jogosultság | Leírás |
| :--- | :--- | :--- | :--- |
| `GET` | `/users/me` | Hitelesített | Az aktuális felhasználó profiljának és egyenlegének lekérdezése |
| `POST` | `/users/me/balance/deposit` | Hitelesített | Az aktuális felhasználó egyenlegének feltöltése (`{ "amount": 500.00 }`) |
| `GET` | `/users/me/bids` | Hitelesített | Az aktuális felhasználó által leadott licitek lapozott listája |

### Aukciók

| Metódus | Végpont | Jogosultság | Leírás |
| :--- | :--- | :--- | :--- |
| `GET` | `/auctions` | Publikus | Az `ACTIVE` státuszú aukciók lapozott listája (alapértelmezetten `endTime ASC` szerint rendezve) |
| `GET` | `/auctions/{id}` | Publikus | Egy adott aukció részleteinek lekérdezése |
| `GET` | `/auctions/seller/{sellerId}` | Publikus | Egy adott eladó által létrehozott aukciók lapozott listája |
| `GET` | `/auctions/won` | Hitelesített | Az aktuális felhasználó által megnyert aukciók lapozott listája |
| `POST` | `/auctions` | Hitelesített | Új aukció létrehozása (a `reservePrice` értéke $\ge$ `startingPrice` kell legyen) |
| `PATCH` | `/auctions/{id}/cancel` | Csak az eladó | Olyan `ACTIVE` aukció visszavonása, amelyre még nem érkezett licit |

### Licitálás

| Metódus | Végpont | Jogosultság | Leírás |
| :--- | :--- | :--- | :--- |
| `POST` | `/auctions/{auctionId}/bids` | Hitelesített | Licit leadása (meg kell felelnie a minimális licitlépcsőnek; zárolja az összeget az egyenlegen) |
| `GET` | `/auctions/{auctionId}/bids` | Publikus | Egy aukció licittörténetének lapozott listája (legfrissebb elöl) |

### Admin (`ROLE_ADMIN` szükséges)

| Metódus | Végpont | Jogosultság | Leírás |
| :--- | :--- | :--- | :--- |
| `PATCH` | `/admin/users/{id}/deactivate` | Admin | Felhasználói fiók deaktiválása |
| `DELETE` | `/admin/auctions/{id}` | Admin | Aukció és a hozzá tartozó licitek törlése (aktív aukció esetén visszatérít a vezető licitálónak) |
| `DELETE` | `/admin/bids/{id}` | Admin | Licit törlése, a `currentHighestBid` újraszámítása és a letétbe helyezett egyenlegek rendezése |

---

## WebSocket (STOMP) API

* Végpont: `/ws` (SockJS engedélyezve)
* Hitelesítés: Az `Authorization: Bearer <jwt>` (vagy `Auth-Token`) fejlécet natív STOMP fejlécként kell átadni a `CONNECT` keretben. A hitelesítetlen vagy deaktivált felhasználók elutasításra kerülnek.

### Feliratkozható témák (Topics)

| Téma (Topic) | Üzenettörzs (Payload) | Kiváltó esemény |
| :--- | :--- | :--- |
| `/topic/auctions/{auctionId}/bids` | `BidBroadcastPayload` (`auctionId`, `newHighestBid`, `highestBidderId`, `bidId`, `timestamp`) | Új licit sikeres adatbázis-véglegesítése (commit) után |
| `/topic/auctions/{auctionId}/status` | `AuctionClosedBroadcastPayload` (`auctionId`, `status`, `finalPrice`, `winnerId`, `reserveMet`, `closedAt`) | Aukció lezárása vagy visszavonása után |

---

## Tesztelés

### Integrációs tesztek

A teljes `@SpringBootTest` tesztkészlet futtatása (futó helyi PostgreSQL konténer szükséges hozzá):

```bash
./gradlew test
```

Tartalmazott tesztosztályok:
* `AuctionAndBiddingIntegrationTest` — Teljes aukciós életciklus, saját aukcióra való licitálás tiltása, túllicitálás és a nyertes mentése.
* `AuctionWebSocketIntegrationTest` — Hitelesített STOMP/SockJS feliratkozás és `AFTER_COMMIT` lezárási értesítések fogadása.
* `AdminIntegrationTest` — Admin licittörlés a legmagasabb licit újraszámításával, aukció törlése, valamint felhasználó deaktiválása (meglévő JWT tokenek és újbóli bejelentkezés tiltása).

### Postman gyűjtemény

Importáld a `springAuction.json` fájlt Postmanbe, és futtasd a gyűjteményt egy futó helyi példány (`http://localhost:8080`) ellen. Lefedi a hitelesítést, a validációs hibákat, az aukció CRUD/visszavonási műveleteket, a licitálási szabályokat, az admin moderációt és a CORS preflight ellenőrzéseket.