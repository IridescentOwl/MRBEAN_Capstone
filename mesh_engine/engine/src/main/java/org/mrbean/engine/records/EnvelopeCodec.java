package org.mrbean.engine.records;

import java.io.*;
import java.util.Arrays;
import org.mrbean.engine.security.Crypto;

/** Bounded canonical decoder. Signature verification is a separate mandatory repository policy. */
public final class EnvelopeCodec {
    private EnvelopeCodec() { }
    public static Envelope decode(byte[] bytes) throws IOException {
        if(bytes.length>8192) throw new IOException("OVERSIZED_ENVELOPE");
        try {
            DataInputStream outer=new DataInputStream(new ByteArrayInputStream(bytes)); byte[] signed=Crypto.field(outer,8192),signature=Crypto.field(outer,512); if(outer.read()!=-1) throw new IOException("TRAILING_ENVELOPE");
            DataInputStream immutable=new DataInputStream(new ByteArrayInputStream(signed)); byte[] context=Crypto.field(immutable,4096),payload=Crypto.field(immutable,8192); if(immutable.read()!=-1) throw new IOException("TRAILING_SIGNED_FIELDS");
            DataInputStream fields=new DataInputStream(new ByteArrayInputStream(context)); if(!"MRBEAN-ENVELOPE-1".equals(Crypto.text(fields,32))) throw new IOException("UNKNOWN_ENVELOPE_VERSION");
            SourceStream source=new SourceStream(Crypto.text(fields,128),Crypto.text(fields,128),Crypto.text(fields,128)); long sequence=Long.parseLong(Crypto.text(fields,20)); Envelope.Kind kind=Envelope.Kind.valueOf(Crypto.text(fields,16)); String profile=Crypto.text(fields,128),recipient=Crypto.text(fields,128); byte[] publicKey=Crypto.field(fields,4096); if(fields.read()!=-1) throw new IOException("TRAILING_CONTEXT");
            Envelope result=new Envelope(source,sequence,kind,profile,recipient,payload,publicKey,signature); if(!Arrays.equals(bytes,result.canonicalBytes())) throw new IOException("NON_CANONICAL_ENVELOPE"); return result;
        } catch(IllegalArgumentException failure) { throw new IOException("MALFORMED_ENVELOPE"); }
    }
}
