package org.globsframework.fix.doc;

import org.globsframework.core.metamodel.GlobModel;
import org.globsframework.core.metamodel.GlobType;
import org.globsframework.core.metamodel.GlobTypeBuilder;
import org.globsframework.core.metamodel.GlobTypeBuilderFactory;
import org.globsframework.core.metamodel.fields.*;
import org.globsframework.core.metamodel.impl.DefaultGlobModel;
import org.globsframework.core.model.Glob;
import org.globsframework.core.model.MutableGlob;
import org.globsframework.fix.FormatDateTime;
import org.globsframework.fix.deserializer.BasicMsgSeqProvider;
import org.globsframework.fix.deserializer.DeserializerFixReaderBuilder;
import org.globsframework.fix.deserializer.FixMessageValue;
import org.globsframework.fix.deserializer.FixReader;
import org.globsframework.fix.dictionary.FixField;
import org.globsframework.fix.dictionary.FixMessageDescriptor;
import org.globsframework.fix.dictionary.FixModel;
import org.globsframework.fix.dictionary.model.FixFieldType;
import org.globsframework.fix.dictionary.model.FixGroupType;
import org.globsframework.fix.dictionary.model.FixMessageType;
import org.globsframework.fix.dictionary.reverter.FixModelToGlobType;
import org.globsframework.fix.dictionary.xml.FieldFactoryImpl;
import org.globsframework.fix.dictionary.xml.ReadFixDictionary;
import org.globsframework.fix.engine.FixMessage;
import org.globsframework.fix.engine.FixMessageImpl;
import org.globsframework.fix.engine.HeaderDesc;
import org.globsframework.fix.engine.SerializerProvider;
import org.globsframework.fix.serializer.FixWriter;
import org.globsframework.fix.serializer.SerializerFixWriterBuilder;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.NoSuchElementException;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Executes the snippets and claims of {@code doc/cookbook.md}. When one of them changes, change the
 * other.
 */
public class CookbookTest {
    private static final String SOH = "\u0001";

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

    public static class Trailer {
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
            symbol = builder.declareStringField("symbol", FixFieldType.create("Symbol"));
            side = builder.declareStringField("side", FixFieldType.create("Side"));
            orderQty = builder.declareIntegerField("orderQty", FixFieldType.create("OrderQty"));
            transactTime = builder.declareDateTimeField("transactTime", FixFieldType.create("TransactTime"));
            execInst = builder.declareStringArrayField("execInst", FixFieldType.create("ExecInst"));
            solicitedFlag = builder.declareBooleanField("solicitedFlag", FixFieldType.create("SolicitedFlag"));
            securityAltIDs = builder.declareGlobArrayField("securityAltIDs", () -> NoSecurityAltID.TYPE);
            TYPE = builder.build();
        }

        public static class NoSecurityAltID {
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

    /** A header missing OrigSendingTime: HeaderDesc.create must refuse it. */
    public static class IncompleteHeader {
        public static final GlobType TYPE;

        static {
            GlobTypeBuilder builder = GlobTypeBuilderFactory.create("IncompleteHeader");
            builder.declareStringField("senderCompID", FixFieldType.create("SenderCompID"));
            builder.declareStringField("targetCompID", FixFieldType.create("TargetCompID"));
            builder.declareStringField("msgType", FixFieldType.create("MsgType"));
            builder.declareIntegerField("msgSeqNum", FixFieldType.create("MsgSeqNum"));
            builder.declareBooleanField("possDupFlag", FixFieldType.create("PossDupFlag"));
            builder.declareStringField("sendingTime", FixFieldType.create("SendingTime"));
            TYPE = builder.build();
        }
    }

    /** An ExecutionReport binding a FLOAT field as a DoubleField: the builders must refuse it. */
    public static class ExecutionReportWithDouble {
        public static final GlobType TYPE;
        public static final DoubleField settlCurrFxRate;

        static {
            GlobTypeBuilder builder = GlobTypeBuilderFactory.create("ExecutionReport");
            builder.addAnnotation(FixMessageType.create("ExecutionReport"));
            settlCurrFxRate = builder.declareDoubleField("settlCurrFxRate", FixFieldType.create("SettlCurrFxRate"));
            TYPE = builder.build();
        }
    }

    private static FixModel loadDictionary() throws IOException {
        return ReadFixDictionary.parse("FIX.4.4", () ->
                new InputStreamReader(CookbookTest.class.getClassLoader().getResourceAsStream("FIX44.xml"),
                        StandardCharsets.UTF_8), new FieldFactoryImpl());
    }

    private static GlobModel globModel() {
        return new DefaultGlobModel(NewOrderSingle.TYPE);
    }

    private static SerializerFixWriterBuilder writerBuilder(FixModel fixModel, GlobModel globModel) {
        return SerializerFixWriterBuilder.create(fixModel, globModel, Header.TYPE, Trailer.TYPE,
                FormatDateTime.shouldRefreshUTC());
    }

    private static FixWriter newWriter(SerializerFixWriterBuilder builder, List<byte[]> sent) {
        return builder.createWriter((data, offset, length) ->
                sent.add(Arrays.copyOfRange(data, offset, offset + length)), new BasicMsgSeqProvider());
    }

    private static FixReader newReader(FixModel fixModel, GlobModel globModel, byte[] bytes) {
        DeserializerFixReaderBuilder builder = DeserializerFixReaderBuilder.create(fixModel, globModel,
                Header.TYPE, Trailer.TYPE);
        ByteArrayInputStream in = new ByteArrayInputStream(bytes);
        return builder.createReader(in::read);
    }

    private static MutableGlob order() {
        return NewOrderSingle.TYPE.instantiate()
                .set(NewOrderSingle.clOrdID, "order-1")
                .set(NewOrderSingle.symbol, "ACME.PA")
                .set(NewOrderSingle.side, "1")
                .set(NewOrderSingle.orderQty, 100)
                .set(NewOrderSingle.transactTime,
                        ZonedDateTime.of(2026, 4, 1, 20, 33, 30, 123_000_000, ZoneId.of("UTC")))
                .set(NewOrderSingle.execInst, new String[]{"1", "G"})
                .set(NewOrderSingle.solicitedFlag, true)
                .set(NewOrderSingle.securityAltIDs, new Glob[]{
                        NewOrderSingle.NoSecurityAltID.TYPE.instantiate()
                                .set(NewOrderSingle.NoSecurityAltID.securityAltID, "ALT1")
                                .set(NewOrderSingle.NoSecurityAltID.securityAltIDSource, "8"),
                        NewOrderSingle.NoSecurityAltID.TYPE.instantiate()
                                .set(NewOrderSingle.NoSecurityAltID.securityAltID, "ALT2")
                                .set(NewOrderSingle.NoSecurityAltID.securityAltIDSource, "4")});
    }

    private static String wireOf(byte[] msg) {
        return new String(msg, StandardCharsets.ISO_8859_1);
    }

    private static List<Integer> tags(byte[] msg) {
        List<Integer> tags = new ArrayList<>();
        for (String field : wireOf(msg).split(SOH)) {
            if (!field.isEmpty()) {
                tags.add(Integer.valueOf(field.substring(0, field.indexOf('='))));
            }
        }
        return tags;
    }

    private static byte[] merge(List<byte[]> datas) {
        int len = datas.stream().mapToInt(d -> d.length).sum();
        byte[] merged = new byte[len];
        int at = 0;
        for (byte[] data : datas) {
            System.arraycopy(data, 0, merged, at, data.length);
            at += data.length;
        }
        return merged;
    }

    /** A raw, correctly framed and checksummed message the model does not know. */
    private static byte[] rawFixMessage(String msgType, String fieldsAfterMsgType) {
        final String body = "35=" + msgType + SOH + fieldsAfterMsgType;
        final String withoutCheckSum = "8=FIX.4.4" + SOH + "9=" + body.length() + SOH + body;
        long sum = 0;
        for (byte b : withoutCheckSum.getBytes(StandardCharsets.ISO_8859_1)) {
            sum += b & 0xFF;
        }
        return (withoutCheckSum + "10=" + String.format("%03d", sum % 256) + SOH)
                .getBytes(StandardCharsets.ISO_8859_1);
    }

    @Test
    void loadTheDictionary() throws IOException {
        FixModel fixModel = loadDictionary();
        assertEquals("FIX.4.4", fixModel.getVersion());
        FixMessageDescriptor nos = fixModel.getMessage("NewOrderSingle");
        assertEquals("D", nos.getMsgType());
        int clOrdIDTag = nos.getElements().stream()
                .filter(e -> e instanceof FixField f && f.getName().equals("ClOrdID"))
                .mapToInt(e -> ((FixField) e).getId())
                .findFirst().orElseThrow();
        assertEquals(11, clOrdIDTag);
    }

    @Test
    void bindingIsByFixNameNotJavaName() {
        assertEquals("NewOrderSingle",
                NewOrderSingle.TYPE.getAnnotation(FixMessageType.UNIQUE_KEY).get(FixMessageType.name));
        assertEquals("ClOrdID",
                NewOrderSingle.clOrdID.findOptAnnotation(FixFieldType.UNIQUE_KEY).map(FixFieldType.name).orElseThrow());
        assertEquals("NoSecurityAltID",
                NewOrderSingle.NoSecurityAltID.TYPE.getAnnotation(FixGroupType.UNIQUE_KEY).get(FixGroupType.name));
    }

    @Test
    void headerDescRequiresTheSevenSessionFields() {
        HeaderDesc headerDesc = HeaderDesc.create(Header.TYPE);   // all seven present: ok
        assertSame(Header.TYPE, headerDesc.headerType());
        assertThrows(NoSuchElementException.class, () -> HeaderDesc.create(IncompleteHeader.TYPE));
    }

    @Test
    void writeAMessage() throws IOException {
        FixModel fixModel = loadDictionary();
        List<byte[]> sent = new ArrayList<>();
        FixWriter writer = newWriter(writerBuilder(fixModel, globModel()), sent);

        writer.write(Header.create("SENDER", "TARGET"), order(), Trailer.TYPE.instantiate(), false);

        assertEquals(1, sent.size());
        byte[] msg = sent.get(0);
        String wire = wireOf(msg);
        assertTrue(wire.startsWith("8=FIX.4.4" + SOH), wire);
        String[] fields = wire.split(SOH);
        assertTrue(fields[1].startsWith("9="), wire);                 // BodyLength second
        assertEquals("35=D", fields[2], wire);                         // MsgType third
        assertTrue(wire.contains(SOH + "49=SENDER" + SOH), wire);
        assertTrue(wire.contains(SOH + "56=TARGET" + SOH), wire);
        assertTrue(wire.contains(SOH + "34=1" + SOH), wire);           // MsgSeqNum filled in (was unset)
        assertTrue(wire.contains(SOH + "52="), wire);                  // SendingTime filled in (was unset)
        assertTrue(wire.contains(SOH + "11=order-1" + SOH), wire);
        assertTrue(wire.contains(SOH + "18=1 G" + SOH), wire);
        assertTrue(wire.contains(SOH + "55=ACME.PA" + SOH), wire);
        assertTrue(wire.contains(SOH + "454=2" + SOH), wire);
        assertTrue(wire.contains(SOH + "455=ALT1" + SOH + "456=8" + SOH), wire);
        assertTrue(wire.contains(SOH + "455=ALT2" + SOH + "456=4" + SOH), wire);
        assertTrue(wire.contains(SOH + "54=1" + SOH), wire);
        assertTrue(wire.contains(SOH + "60=20260401-20:33:30.123" + SOH), wire);
        assertTrue(wire.contains(SOH + "38=100" + SOH), wire);
        assertTrue(wire.contains(SOH + "377=Y" + SOH), wire);
        assertTrue(wire.endsWith(SOH), wire);
        assertTrue(fields[fields.length - 1].matches("10=\\d{3}"), wire);   // CheckSum, always 3 digits

        // fields go out in dictionary order, not in the order they were set
        assertEquals(List.of(8, 9, 35, 49, 56, 34, 52, 11, 18, 55, 454, 455, 456, 455, 456, 54, 60, 38, 377, 10),
                tags(msg));

        // a second message gets the next sequence number; an explicit MsgSeqNum is respected
        writer.write(Header.create("SENDER", "TARGET"), order(), Trailer.TYPE.instantiate(), false);
        assertTrue(wireOf(sent.get(1)).contains(SOH + "34=2" + SOH), wireOf(sent.get(1)));
        writer.write(Header.create("SENDER", "TARGET").set(Header.msgSeqNum, 41), order(),
                Trailer.TYPE.instantiate(), false);
        assertTrue(wireOf(sent.get(2)).contains(SOH + "34=41" + SOH), wireOf(sent.get(2)));
    }

    @Test
    void unsetFieldsAndEmptyGroupsAreNotWritten() throws IOException {
        FixModel fixModel = loadDictionary();
        List<byte[]> sent = new ArrayList<>();
        FixWriter writer = newWriter(writerBuilder(fixModel, globModel()), sent);

        writer.write(Header.create("SENDER", "TARGET"),
                NewOrderSingle.TYPE.instantiate().set(NewOrderSingle.clOrdID, "order-1"),
                Trailer.TYPE.instantiate(), false);

        String wire = wireOf(sent.get(0));
        assertTrue(wire.contains(SOH + "11=order-1" + SOH), wire);
        for (String absent : new String[]{"55=", "18=", "454=", "54=", "60=", "38=", "377="}) {
            assertFalse(wire.contains(SOH + absent), absent + " must not be written when unset: " + wire);
        }
        assertEquals(List.of(8, 9, 35, 49, 56, 34, 52, 11, 10), tags(sent.get(0)));
    }

    @Test
    void aMessageBuiltFieldByFieldIsStillWrittenInDictionaryOrder() throws IOException {
        FixModel fixModel = loadDictionary();
        List<byte[]> sent = new ArrayList<>();
        FixWriter writer = newWriter(writerBuilder(fixModel, globModel()), sent);

        FixMessage message = FixMessageImpl.fromType(Header.create("SENDER", "TARGET"), NewOrderSingle.TYPE, null);
        message.update(NewOrderSingle.solicitedFlag, true);   // late in the dictionary
        message.update(NewOrderSingle.clOrdID, "order-1");     // first in the dictionary
        writer.write(message);

        assertEquals(List.of(8, 9, 35, 49, 56, 34, 52, 11, 377, 10), tags(sent.get(0)));
    }

    @Test
    void readAMessageBack() throws IOException {
        FixModel fixModel = loadDictionary();
        GlobModel globModel = globModel();
        List<byte[]> sent = new ArrayList<>();
        FixWriter writer = newWriter(writerBuilder(fixModel, globModel), sent);
        writer.write(Header.create("SENDER", "TARGET"), order(), Trailer.TYPE.instantiate(), false);

        FixReader reader = newReader(fixModel, globModel, sent.get(0));
        FixMessageValue read = reader.read();
        assertNotNull(read);
        assertNull(read.decodeError());

        Glob header = read.header();
        assertEquals("SENDER", header.get(Header.senderCompID));
        assertEquals("TARGET", header.get(Header.targetCompID));
        assertEquals("D", header.get(Header.msgType));
        assertEquals(1, header.get(Header.msgSeqNum));
        assertNotNull(header.get(Header.sendingTime));

        Glob body = read.message();
        assertSame(NewOrderSingle.TYPE, body.getType());
        assertEquals("order-1", body.get(NewOrderSingle.clOrdID));
        assertEquals("ACME.PA", body.get(NewOrderSingle.symbol));
        assertEquals("1", body.get(NewOrderSingle.side));
        assertEquals(100, body.get(NewOrderSingle.orderQty));
        assertEquals(ZonedDateTime.of(2026, 4, 1, 20, 33, 30, 123_000_000, ZoneId.of("UTC")).toInstant(),
                body.get(NewOrderSingle.transactTime).toInstant());
        assertArrayEquals(new String[]{"1", "G"}, body.get(NewOrderSingle.execInst));
        assertTrue(body.get(NewOrderSingle.solicitedFlag));
        Glob[] altIDs = body.get(NewOrderSingle.securityAltIDs);
        assertEquals(2, altIDs.length);
        assertEquals("ALT1", altIDs[0].get(NewOrderSingle.NoSecurityAltID.securityAltID));
        assertEquals("8", altIDs[0].get(NewOrderSingle.NoSecurityAltID.securityAltIDSource));
        assertEquals("ALT2", altIDs[1].get(NewOrderSingle.NoSecurityAltID.securityAltID));
        assertEquals("4", altIDs[1].get(NewOrderSingle.NoSecurityAltID.securityAltIDSource));

        assertNotNull(read.trailer());
        String wire = wireOf(sent.get(0));
        String checkSumField = wire.substring(wire.lastIndexOf(SOH + "10=") + 1);
        assertEquals(Integer.parseInt(checkSumField.substring(3, 6)), (int) read.trailer().get(Trailer.checkSum));
    }

    @Test
    void theReaderStreamsAndResynchronizes() throws IOException {
        FixModel fixModel = loadDictionary();
        GlobModel globModel = globModel();
        List<byte[]> sent = new ArrayList<>();
        FixWriter writer = newWriter(writerBuilder(fixModel, globModel), sent);
        writer.write(Header.create("SENDER", "TARGET"), order(), null, false);
        writer.write(Header.create("SENDER", "TARGET"),
                NewOrderSingle.TYPE.instantiate().set(NewOrderSingle.clOrdID, "order-2"), null, false);
        writer.write(Header.create("SENDER", "TARGET"),
                NewOrderSingle.TYPE.instantiate().set(NewOrderSingle.clOrdID, "order-3"), null, false);

        // a TCP read can return any number of bytes: one byte at a time must work
        ByteArrayInputStream stream = new ByteArrayInputStream(merge(sent));
        DeserializerFixReaderBuilder builder = DeserializerFixReaderBuilder.create(fixModel, globModel,
                Header.TYPE, Trailer.TYPE);
        FixReader reader = builder.createReader((buf, offset, len) -> stream.read(buf, offset, 1));
        for (int i = 1; i <= 3; i++) {
            FixMessageValue read = reader.read();
            assertNotNull(read);
            assertEquals("order-" + i, read.message().get(NewOrderSingle.clOrdID));
            assertEquals(i, read.header().get(Header.msgSeqNum));
        }
    }

    @Test
    void aGarbledChecksumMessageIsSkippedAndTheStreamResynchronizes() throws IOException {
        FixModel fixModel = loadDictionary();
        GlobModel globModel = globModel();
        List<byte[]> sent = new ArrayList<>();
        FixWriter writer = newWriter(writerBuilder(fixModel, globModel), sent);
        writer.write(Header.create("SENDER", "TARGET"), order(), null, false);
        writer.write(Header.create("SENDER", "TARGET"),
                NewOrderSingle.TYPE.instantiate().set(NewOrderSingle.clOrdID, "order-2"), null, false);

        byte[] merged = merge(sent);
        int at = indexOf(merged, ("11=order-1").getBytes(StandardCharsets.ISO_8859_1));
        assertTrue(at > 0);
        merged[at + 3] = 'X';   // corrupt the body without touching the transmitted checksum

        FixReader reader = newReader(fixModel, globModel, merged);
        FixMessageValue read = reader.read();               // the garbled message is skipped per the FIX spec
        assertEquals("order-2", read.message().get(NewOrderSingle.clOrdID));
        assertEquals(2, read.header().get(Header.msgSeqNum));
    }

    @Test
    void anUnknownMsgTypeComesBackAsADecodeError() throws IOException {
        FixModel fixModel = loadDictionary();
        GlobModel globModel = globModel();
        List<byte[]> sent = new ArrayList<>();
        FixWriter writer = newWriter(writerBuilder(fixModel, globModel), sent);
        writer.write(Header.create("SENDER", "TARGET"),
                NewOrderSingle.TYPE.instantiate().set(NewOrderSingle.clOrdID, "order-1"), null, false);

        byte[] unknown = rawFixMessage("ZZ",
                "49=SENDER" + SOH + "56=TARGET" + SOH + "34=1" + SOH + "52=20260711-10:00:00.000" + SOH + "777=hello" + SOH);
        List<byte[]> stream = new ArrayList<>();
        stream.add(unknown);
        stream.add(sent.get(0));

        FixReader reader = newReader(fixModel, globModel, merge(stream));
        FixMessageValue unknownRead = reader.read();
        assertNull(unknownRead.message());
        assertNotNull(unknownRead.decodeError());
        assertEquals(11, unknownRead.decodeError().sessionRejectReason());   // the session layer must Reject
        assertEquals("ZZ", unknownRead.header().get(Header.msgType));
        // the stream is still in sync: the next message is read normally
        FixMessageValue next = reader.read();
        assertNull(next.decodeError());
        assertEquals("order-1", next.message().get(NewOrderSingle.clOrdID));
    }

    @Test
    void aWrongBeginStringThrows() throws IOException {
        FixModel fixModel = loadDictionary();
        GlobModel globModel = globModel();
        List<byte[]> sent = new ArrayList<>();
        FixWriter writer = newWriter(writerBuilder(fixModel, globModel), sent);
        writer.write(Header.create("SENDER", "TARGET"),
                NewOrderSingle.TYPE.instantiate().set(NewOrderSingle.clOrdID, "order-1"), null, false);

        byte[] msg = sent.get(0);
        assertEquals('4', msg[8]);
        msg[8] = '2';   // 8=FIX.4.4 -> 8=FIX.4.2

        FixReader reader = newReader(fixModel, globModel, msg);
        RuntimeException exception = assertThrows(RuntimeException.class, reader::read);
        assertTrue(exception.getMessage().contains("invalid version"),
                "expected a version error but got: " + exception.getMessage());
    }

    @Test
    void multipleValueStringIsOneSpaceSeparatedTagAndEmptyElementsAreDropped() throws IOException {
        FixModel fixModel = loadDictionary();
        GlobModel globModel = globModel();
        List<byte[]> sent = new ArrayList<>();
        FixWriter writer = newWriter(writerBuilder(fixModel, globModel), sent);

        writer.write(Header.create("SENDER", "TARGET"),
                NewOrderSingle.TYPE.instantiate()
                        .set(NewOrderSingle.clOrdID, "order-1")
                        .set(NewOrderSingle.execInst, new String[]{"1", "", "G"}),
                null, false);

        String wire = wireOf(sent.get(0));
        assertTrue(wire.contains(SOH + "18=1 G" + SOH), wire);
        assertFalse(wire.contains(SOH + "18=1  G" + SOH), wire);

        FixMessageValue read = newReader(fixModel, globModel, sent.get(0)).read();
        assertArrayEquals(new String[]{"1", "G"}, read.message().get(NewOrderSingle.execInst));
    }

    @Test
    void typesCanBeGeneratedFromTheDictionary() throws IOException {
        FixModel fixModel = loadDictionary();
        FixModelToGlobType.FixGlobType types = FixModelToGlobType.toType(fixModel);
        GlobType nos = Arrays.stream(types.messages())
                .filter(t -> t.getAnnotation(FixMessageType.UNIQUE_KEY).get(FixMessageType.name).equals("NewOrderSingle"))
                .findFirst().orElseThrow();
        // no static fields on a generated type: look them up by name
        assertInstanceOf(StringField.class, nos.getField("ClOrdID"));
        assertInstanceOf(StringArrayField.class, nos.getField("ExecInst"));       // MULTIPLEVALUESTRING
        assertInstanceOf(StringField.class, nos.getField("OrderQty"));           // QTY -> StringField
        GlobType noSecurityAltID = nos.getField("NoSecurityAltID").asGlobArrayField().getTargetType();
        assertEquals("NoSecurityAltID",
                noSecurityAltID.getAnnotation(FixGroupType.UNIQUE_KEY).get(FixGroupType.name));

        Glob order = nos.instantiate()
                .set(nos.getField("ClOrdID").asStringField(), "order-1");
        assertEquals("order-1", order.get(nos.getField("ClOrdID").asStringField()));
    }

    @Test
    void aGeneratedTypeWithAFloatFieldIsRejectedByTheBuilders() throws IOException {
        FixModel fixModel = loadDictionary();
        GlobType generated = Arrays.stream(FixModelToGlobType.toType(fixModel).messages())
                .filter(t -> t.getAnnotation(FixMessageType.UNIQUE_KEY).get(FixMessageType.name).equals("NewOrderSingle"))
                .findFirst().orElseThrow();
        assertInstanceOf(DoubleField.class, generated.getField("Factor"));  // FLOAT -> DoubleField, via the Instrument component

        // NewOrderSingle's tree contains FLOAT fields, so the generated type cannot be used with the builders
        RuntimeException exception = assertThrows(RuntimeException.class, () ->
                SerializerFixWriterBuilder.create(fixModel, new DefaultGlobModel(generated), Header.TYPE, Trailer.TYPE,
                        FormatDateTime.shouldRefreshUTC()));
        assertTrue(exception.getMessage().contains("not managed"), exception.getMessage());

        // same for a hand-written type binding a FLOAT field as DoubleField
        RuntimeException readerException = assertThrows(RuntimeException.class, () ->
                DeserializerFixReaderBuilder.create(fixModel, new DefaultGlobModel(ExecutionReportWithDouble.TYPE),
                        Header.TYPE, Trailer.TYPE));
        assertTrue(readerException.getMessage().contains("Unsupported field type"), readerException.getMessage());
    }

    @Test
    void sessionLayerWiring() throws IOException {
        FixModel fixModel = loadDictionary();
        GlobModel globModel = globModel();
        SerializerFixWriterBuilder writerBuilder = writerBuilder(fixModel, globModel);
        DeserializerFixReaderBuilder readerBuilder = DeserializerFixReaderBuilder.create(fixModel, globModel,
                Header.TYPE, Trailer.TYPE);
        HeaderDesc headerDesc = HeaderDesc.create(Header.TYPE);   // throws if one of the 7 fields is missing
        SerializerProvider provider = new SerializerProvider() {
            public HeaderDesc getHeaderDesc(String sender, String target) { return headerDesc; }
            public DeserializerFixReaderBuilder getReader(String sender, String target) { return readerBuilder; }
            public SerializerFixWriterBuilder getWriter(String sender, String target) { return writerBuilder; }
        };
        assertSame(headerDesc, provider.getHeaderDesc("SENDER", "TARGET"));
        assertSame(readerBuilder, provider.getReader("SENDER", "TARGET"));
        assertSame(writerBuilder, provider.getWriter("SENDER", "TARGET"));
    }

    private static int indexOf(byte[] msg, byte[] wanted) {
        for (int i = 0; i <= msg.length - wanted.length; i++) {
            if (Arrays.equals(msg, i, i + wanted.length, wanted, 0, wanted.length)) {
                return i;
            }
        }
        return -1;
    }
}
