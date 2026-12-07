# globs-fix cookbook

`org.globsframework:globs-fix` (5.4-SNAPSHOT in this repo) — a FIX 4.4 engine where messages are Globs instead
of generated classes: the binding between a `GlobType` and the wire is annotation-driven and resolved once at
startup into flat lookup tables, so the per-message path does no reflection. Read the core cookbook first
(declaring a type, set/unset). Every snippet is executed by
`src/test/java/org/globsframework/fix/doc/CookbookTest.java`: keep the two in sync.

```java
import org.globsframework.fix.FormatDateTime;
import org.globsframework.fix.deserializer.*;     // FixReader, FixMessageValue, DeserializerFixReaderBuilder, BasicMsgSeqProvider
import org.globsframework.fix.dictionary.xml.*;   // ReadFixDictionary, FieldFactoryImpl + FixModel, FixField, FixMessageDescriptor
import org.globsframework.fix.dictionary.model.*; // FixMessageType, FixFieldType, FixGroupType
import org.globsframework.fix.dictionary.reverter.FixModelToGlobType;
import org.globsframework.fix.engine.*;         // HeaderDesc, FixMessage, FixMessageImpl, SerializerProvider
import org.globsframework.fix.serializer.*;       // FixWriter, SerializerFixWriterBuilder
```

## Load the dictionary

```java
FixModel fixModel = ReadFixDictionary.parse("FIX.4.4",
        () -> new InputStreamReader(loader.getResourceAsStream("FIX44.xml"), StandardCharsets.UTF_8),
        new FieldFactoryImpl());
String version = fixModel.getVersion();                             // "FIX.4.4", written as BeginString(8)
FixMessageDescriptor nos = fixModel.getMessage("NewOrderSingle");  // name, msgtype "D", ordered elements
int clOrdIDTag = nos.getElements().stream()
        .filter(e -> e instanceof FixField f && f.getName().equals("ClOrdID"))
        .mapToInt(e -> ((FixField) e).getId())
        .findFirst().orElseThrow();                                 // 11
```

The dictionary is a QuickFIX-style XML file, parsed in **four SAX passes** over the same document (fields,
components, messages, header/trailer) because of forward references — that is why `parse` takes a
`Supplier<Reader>`, not a `Reader`.

## Bind a GlobType to a FIX message

Matching is by **FIX name**, never by Java name — the Java field names are free:

| Annotation | Placed on | Meaning |
| --- | --- | --- |
| `FixMessageType.create("NewOrderSingle")` | a `GlobType` | `<message name="NewOrderSingle">` |
| `FixFieldType.create("ClOrdID")` | a `Field` | `<field name="ClOrdID">`, which supplies the tag number |
| `FixGroupType.create("NoSecurityAltID")` | the **target type** of a `GlobArrayField` | repeating group; the value is the group's count field name |
| `FixComponentType.create("Instrument")` | a `GlobType` | component marker — components are *flattened* (below) |

```java
public static class NewOrderSingle {
    public static final GlobType TYPE;
    public static final StringField clOrdID;
    public static final StringField symbol;
    public static final StringField side;
    public static final IntegerField orderQty;
    public static final DateTimeField transactTime;
    public static final StringArrayField execInst;
    public static final BooleanField solicitedFlag;
    public static final GlobArrayField<NoSecurityAltID> securityAltIDs;

    static {
        GlobTypeBuilder builder = GlobTypeBuilderFactory.create("NewOrderSingle");
        builder.addAnnotation(FixMessageType.create("NewOrderSingle"));
        clOrdID = builder.declareStringField("clOrdID", FixFieldType.create("ClOrdID"));
        symbol = builder.declareStringField("symbol", FixFieldType.create("Symbol"));   // Instrument is flattened: declare it inline
        side = builder.declareStringField("side", FixFieldType.create("Side"));
        orderQty = builder.declareIntegerField("orderQty", FixFieldType.create("OrderQty"));
        transactTime = builder.declareDateTimeField("transactTime", FixFieldType.create("TransactTime"));
        execInst = builder.declareStringArrayField("execInst", FixFieldType.create("ExecInst"));
        solicitedFlag = builder.declareBooleanField("solicitedFlag", FixFieldType.create("SolicitedFlag"));
        securityAltIDs = builder.declareGlobArrayField("securityAltIDs", () -> NoSecurityAltID.TYPE);
        TYPE = builder.build();
    }

    public static class NoSecurityAltID {                 // a repeating group entry
        public static final GlobType TYPE;
        public static final StringField securityAltID;
        public static final StringField securityAltIDSource;

        static {
            GlobTypeBuilder builder = GlobTypeBuilderFactory.create("NoSecurityAltID");
            builder.addAnnotation(FixGroupType.create("NoSecurityAltID"));
            securityAltID = builder.declareStringField("securityAltID", FixFieldType.create("SecurityAltID"));
            securityAltIDSource = builder.declareStringField("securityAltIDSource", FixFieldType.create("SecurityAltIDSource"));
            TYPE = builder.build();
        }
    }
}
```

- Tags present in the dictionary but absent from the `GlobType` are **skipped on read** and logged at debug on
  write: a type only declares the fields the application cares about.
- The admin messages (Logon, Logout, Heartbeat, …) are merged automatically from `FixAdminModel.MODEL` — never
  redeclare them. A `GlobField` (nested, non-array) inside a message is not supported; components are
  flattened, so declare `Symbol` directly on the message type.

## Header and trailer types

The header type must declare the seven session-critical fields, resolved by FIX name — `HeaderDesc.create`
throws if any is missing. The trailer just declares `Signature` and `CheckSum` (`CheckSum(10)` is written by the
engine itself):

```java
public static class Header {
    public static final GlobType TYPE;
    public static final StringField senderCompID;
    public static final StringField targetCompID;
    public static final StringField msgType;
    public static final IntegerField msgSeqNum;
    public static final BooleanField possDupFlag;
    public static final StringField sendingTime;
    public static final StringField origSendingTime;

    static {
        GlobTypeBuilder builder = GlobTypeBuilderFactory.create("Header");
        senderCompID = builder.declareStringField("senderCompID", FixFieldType.create("SenderCompID"));
        targetCompID = builder.declareStringField("targetCompID", FixFieldType.create("TargetCompID"));
        msgType = builder.declareStringField("msgType", FixFieldType.create("MsgType"));
        msgSeqNum = builder.declareIntegerField("msgSeqNum", FixFieldType.create("MsgSeqNum"));
        possDupFlag = builder.declareBooleanField("possDupFlag", FixFieldType.create("PossDupFlag"));
        sendingTime = builder.declareStringField("sendingTime", FixFieldType.create("SendingTime"));
        origSendingTime = builder.declareStringField("origSendingTime", FixFieldType.create("OrigSendingTime"));
        TYPE = builder.build();
    }

    public static MutableGlob create(String sender, String target) {
        return TYPE.instantiate().set(senderCompID, sender).set(targetCompID, target);
    }
}

public static class Trailer {                            // CheckSum(10) is written by the engine itself
    public static final GlobType TYPE;
    public static final StringField signature;
    public static final IntegerField checkSum;

    static {
        GlobTypeBuilder builder = GlobTypeBuilderFactory.create("Trailer");
        signature = builder.declareStringField("signature", FixFieldType.create("Signature"));
        checkSum = builder.declareIntegerField("checkSum", FixFieldType.create("CheckSum"));
        TYPE = builder.build();
    }
}
```

## Write a message

```java
GlobModel globModel = new DefaultGlobModel(NewOrderSingle.TYPE);   // admin types are added automatically
SerializerFixWriterBuilder writerBuilder = SerializerFixWriterBuilder.create(fixModel, globModel,
        Header.TYPE, Trailer.TYPE, FormatDateTime.shouldRefreshUTC());
List<byte[]> sent = new ArrayList<>();
FixWriter writer = writerBuilder.createWriter(
        (data, offset, length) -> sent.add(Arrays.copyOfRange(data, offset, offset + length)),
        new BasicMsgSeqProvider());                     // MsgSeqProvider: current/next/revert/reset

MutableGlob order = NewOrderSingle.TYPE.instantiate()
        .set(NewOrderSingle.clOrdID, "order-1")
        .set(NewOrderSingle.symbol, "ACME.PA")
        .set(NewOrderSingle.side, "1")
        .set(NewOrderSingle.orderQty, 100)
        .set(NewOrderSingle.transactTime, ZonedDateTime.of(2026, 4, 1, 20, 33, 30, 123_000_000, ZoneId.of("UTC")))
        .set(NewOrderSingle.execInst, new String[]{"1", "G"})
        .set(NewOrderSingle.solicitedFlag, true)
        .set(NewOrderSingle.securityAltIDs, new Glob[]{
                NewOrderSingle.NoSecurityAltID.TYPE.instantiate()
                        .set(NewOrderSingle.NoSecurityAltID.securityAltID, "ALT1")
                        .set(NewOrderSingle.NoSecurityAltID.securityAltIDSource, "8"),
                NewOrderSingle.NoSecurityAltID.TYPE.instantiate()
                        .set(NewOrderSingle.NoSecurityAltID.securityAltID, "ALT2")
                        .set(NewOrderSingle.NoSecurityAltID.securityAltIDSource, "4")});
writer.write(Header.create("SENDER", "TARGET"), order, Trailer.TYPE.instantiate(), false);

String wire = new String(sent.get(0), StandardCharsets.ISO_8859_1);
// 8=FIX.4.4 | 9=… | 35=D | 49=SENDER | 56=TARGET | 34=1 | 52=… | 11=order-1 | 18=1 G | 55=ACME.PA |
// 454=2 | 455=ALT1 | 456=8 | 455=ALT2 | 456=4 | 54=1 | 60=20260401-20:33:30.123 | 38=100 | 377=Y | 10=…
```

- Fields go out in **dictionary order** (11, 18, 55, 454, 54, 60, 38, 377 here), never in the order you set
  them — including inside a repeating group, whose entries FIX frames on its first field. The same holds for
  a message built field by field: `FixMessage m = FixMessageImpl.fromType(header, NewOrderSingle.TYPE, null);`
  then `m.update(field, value)` in any order — 11 still goes out before 377.
- A field that is not set writes nothing; a group with no entry is omitted entirely, count included.
- `MsgSeqNum(34)` and `SendingTime(52)` are filled in **only when unset**; the sequence number is reverted if
  writing throws. `8=BeginString`, `9=BodyLength` and `35=MsgType` are back-filled in front of the body,
  `10=CheckSum` (sum mod 256, always 3 digits) is appended.

## Read a message

```java
DeserializerFixReaderBuilder readerBuilder = DeserializerFixReaderBuilder.create(fixModel, globModel,
        Header.TYPE, Trailer.TYPE);
FixReader reader = readerBuilder.createReader(inputStream::read);   // ByteReader: int read(byte[] buf, int off, int len)
FixMessageValue read = reader.read();
Glob header = read.header();                          // routed header Glob: SenderCompID, MsgSeqNum, …
Glob body = read.message();                           // the GlobType chosen by MsgType(35)
assertEquals("order-1", body.get(NewOrderSingle.clOrdID));
```

- The reader streams from a `ByteReader` and resynchronizes on fragmented reads (one byte at a time works); a
  message whose checksum does not verify is skipped and the next valid one is returned.
- A well-framed message with an **unknown MsgType** comes back with `read.message() == null` and
  `read.decodeError()` set (`sessionRejectReason` 11) — the session layer must Reject and consume the seqnum.
- A wrong `BeginString(8)` throws a `RuntimeException` ("invalid version. …").

## Field kinds on the wire

The tag number comes from the dictionary; the rendering comes from the **glob field kind** (the builders'
startup switch covers these, anything else throws — see Pitfalls):

| glob field | FIX types bound this way | on the wire |
| --- | --- | --- |
| `StringField` | everything except the rows below (`QTY`, `PRICE`, … included) | ISO-8859-1 text |
| `IntegerField` | `INT`, `SEQNUM`, `LENGTH`, `NUMINGROUP`, and hand-written `QTY` | decimal |
| `BooleanField` | `BOOLEAN` | `Y` / `N` |
| `DateTimeField` (`ZonedDateTime`) | `UTCTIMESTAMP`, hand-written | `yyyyMMdd-HH:mm:ss.SSS` in GMT |
| `StringArrayField` | `MULTIPLEVALUESTRING` | one tag, space-separated: `18=1 G` |
| `StringField` / `BytesField` | `DATA` | raw bytes, preceded by its `LENGTH` field (written from the payload) |

Empty elements of a `StringArrayField` are dropped on write; the reader splits on `" "`. Fields are separated by
SOH (`0x1`); the whole message is ISO-8859-1.

## Generate the GlobTypes from the dictionary

When no hand-written type is wanted, `FixModelToGlobType` builds them straight from the `FixModel`:

```java
FixModelToGlobType.FixGlobType types = FixModelToGlobType.toType(fixModel);   // header(), footer(), messages[]
GlobType nos = Arrays.stream(types.messages())
        .filter(t -> t.getAnnotation(FixMessageType.UNIQUE_KEY).get(FixMessageType.name).equals("NewOrderSingle"))
        .findFirst().orElseThrow();
Glob order = nos.instantiate()
        .set(nos.getField("ClOrdID").asStringField(), "order-1");   // no static fields: look them up by name
```

`FixModelToGlobType` maps `INT`/`NUMINGROUP`/`LENGTH`/`SEQNUM` → `IntegerField`, `BOOLEAN` → `BooleanField`,
`FLOAT` → `DoubleField`, `MULTIPLEVALUESTRING` → `StringArrayField`, `DATA` → `BytesField`, everything else →
`StringField`. Beware: a generated type binds a `DoubleField` for every `FLOAT` field in the message tree, and
the builders reject `DoubleField` (Pitfalls) — `NewOrderSingle` is such a message (its `Instrument` component
has `Factor`), so for it, hand-write the type and bind `FLOAT` fields as `StringField`.

## Session layer

`FixSessionImpl` implements the FIX 4.4 session rules (logon/logout handshake, sequence numbers, gap fill,
resend, `PossDupFlag`/`OrigSendingTime`, heartbeat, test request) as a state machine. The builders above are
shared through a `SerializerProvider`:

```java
HeaderDesc headerDesc = HeaderDesc.create(Header.TYPE);   // throws if one of the 7 fields is missing
SerializerProvider provider = new SerializerProvider() {
    public HeaderDesc getHeaderDesc(String sender, String target) { return headerDesc; }
    public DeserializerFixReaderBuilder getReader(String sender, String target) { return readerBuilder; }
    public SerializerFixWriterBuilder getWriter(String sender, String target) { return writerBuilder; }
};
```

`FixServer` (accept loop over a `ServerSocket`, `acceptAsAcceptor()` / `acceptAsInitiator(sender, target)`) and
`FixConnectionFactory` wrap each socket into a `ByteReader` + `Publish` and start a `FixSessionImpl` — the FIX
4.4 session state machine (logon/logout, sequence numbers, gap fill, resend, `PossDupFlag`, heartbeat, test
request). Application code plugs in through `UserLogonSessionFactory` → `UserSession` → `AppMessageReceiver`;
resend cache and inbound sequence state come from `FixInfoProvider.DataAdapt` (`NoCacheDataAdapt` /
`InMemoryCacheDataAdapt`). Use `FormatDateTime.autoRefreshUTC(scheduler)` in production and
`FormatDateTime.shouldRefreshUTC()` in tests.

## Pitfalls

- Matching is by FIX name: renaming a Java field changes nothing on the wire; two fields annotated with the
  same FIX name on one type throw at builder time.
- Bind FLOAT fields as `StringField`: the builders handle String/Integer/Boolean/DateTime/StringArray/Bytes
  (plus `GlobArrayField` groups) only — a `DoubleField` makes `SerializerFixWriterBuilder.create` throw
  `"Type DOUBLE not managed on …"` (the reader builder: `"Unsupported field type: DOUBLE"`). This is why a type
  generated by `FixModelToGlobType` for a message with a `FLOAT` field in its tree cannot be used with the
  builders as is.
- A header type missing one of the seven session fields makes `HeaderDesc.create` throw; never redeclare the
  admin messages (`FixAdminModel.MODEL` is merged into every model).
- `MULTIPLEVALUESTRING`: empty elements are dropped on write and the reader splits on space, so a value
  containing a space cannot round-trip.
- A bad checksum is not an error: the message is skipped and the stream resynchronizes; a wrong BeginString
  *is* an error and throws.
- Build the reader/writer builders once and share them — they resolve the model into lookup tables at
  creation; per connection, call `createWriter(publish, msgSeqProvider)` / `createReader(byteReader)`.
- Everything on the wire is ISO-8859-1 with SOH (`0x1`) separators — not UTF-8, not printable.
