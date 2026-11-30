package org.mrbean.engine.transport;
import java.nio.ByteBuffer;
import java.io.ByteArrayOutputStream;
import java.util.*;
/** Wire v1: 12-byte header, bounded single-message ordered reassembly per link. */
public final class Frames {
    public static final int MAX=16384,HEADER=12;
    public static List<byte[]> split(int id,byte[] message,int packetBytes) {
        if(message.length<1||message.length>MAX||packetBytes<20||packetBytes>512) throw new IllegalArgumentException("FRAME_SIZE");
        int payload=packetBytes-HEADER,count=(message.length+payload-1)/payload; List<byte[]> packets=new ArrayList<>();
        for(int index=0,offset=0;offset<message.length;index++,offset+=payload) {
            int length=Math.min(payload,message.length-offset); ByteBuffer b=ByteBuffer.allocate(HEADER+length);
            b.put((byte)0x4d).put((byte)1).putInt(id).putShort((short)index).putShort((short)count).putShort((short)message.length).put(message,offset,length); packets.add(b.array());
        }
        return packets;
    }
    public static final class Receiver {
        private ByteArrayOutputStream buffer; private int id,index,count,total; private long deadline;
        public byte[] accept(byte[] packet,long now) {
            try {
                if(packet==null||packet.length<=HEADER||packet.length>512) throw new IllegalArgumentException("FRAME_SIZE");
                ByteBuffer b=ByteBuffer.wrap(packet);
                if(b.get()!=0x4d||b.get()!=1) throw new IllegalArgumentException("FRAME_VERSION");
                int nextId=b.getInt(),part=b.getShort()&65535,parts=b.getShort()&65535,size=b.getShort()&65535;
                if(size<1||size>MAX||parts<1||parts>2048||part>=parts) throw new IllegalArgumentException("FRAME_BOUNDS");
                if(buffer!=null&&now>deadline) { buffer=null; throw new IllegalArgumentException("FRAME_TIMEOUT"); }
                if(buffer==null) { if(part!=0) throw new IllegalArgumentException("FRAME_ORDER"); buffer=new ByteArrayOutputStream(size); id=nextId; index=0; count=parts; total=size; deadline=now+10000; }
                if(nextId!=id||part!=index||parts!=count||size!=total||buffer.size()+b.remaining()>total) throw new IllegalArgumentException("FRAME_ORDER");
                buffer.write(packet,HEADER,b.remaining()); index++;
                if(index==count) { if(buffer.size()!=total) throw new IllegalArgumentException("TRUNCATED_MESSAGE"); byte[] message=buffer.toByteArray(); buffer=null; return message; }
                if(buffer.size()>=total) throw new IllegalArgumentException("FRAME_COUNT");
                return null;
            } catch(RuntimeException failure) { buffer=null; throw failure; }
        }
    }
}
