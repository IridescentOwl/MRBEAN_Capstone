package org.mrbean.engine.transport;
import java.io.*;
import java.net.Socket;
import java.net.SocketTimeoutException;
/** Socket length prefix surrounds exactly the existing bounded BLE frame, never a new record format. */
public final class SocketFrames {
    private SocketFrames() { }
    public static byte[] read(DataInputStream input) throws IOException {
        int size=input.readInt(); if(size<=Frames.HEADER||size>512) throw new IOException("SOCKET_FRAME_BOUNDS");
        byte[] packet=new byte[size]; input.readFully(packet); return packet;
    }
    /** Idle wait is separate from a fixed whole-frame deadline, including a partial length prefix. */
    public static byte[] read(Socket socket,DataInputStream input,int frameMillis) throws IOException {
        if(frameMillis<1||frameMillis>10000) throw new IllegalArgumentException("FRAME_DEADLINE");
        socket.setSoTimeout(120000); int first=input.readUnsignedByte(); long deadline=System.nanoTime()+frameMillis*1000000L;
        try {
            byte[] prefix=new byte[3]; readUntil(socket,input,prefix,deadline);
            int size=(first<<24)|((prefix[0]&255)<<16)|((prefix[1]&255)<<8)|(prefix[2]&255);
            if(size<=Frames.HEADER||size>512) throw new IOException("SOCKET_FRAME_BOUNDS");
            byte[] packet=new byte[size]; readUntil(socket,input,packet,deadline); return packet;
        } finally { if(!socket.isClosed()) socket.setSoTimeout(120000); }
    }
    private static void readUntil(Socket socket,DataInputStream input,byte[] target,long deadline) throws IOException {
        int offset=0; while(offset<target.length) {long remaining=deadline-System.nanoTime(); if(remaining<=0) throw new SocketTimeoutException("PARTIAL_FRAME_TIMEOUT"); socket.setSoTimeout((int)Math.max(1,(remaining+999999)/1000000)); int count=input.read(target,offset,target.length-offset); if(count<0) throw new EOFException("PARTIAL_FRAME_EOF"); offset+=count;}
    }
    public static void write(DataOutputStream output,byte[] frame) throws IOException { if(frame.length<=Frames.HEADER||frame.length>512) throw new IOException("SOCKET_FRAME_BOUNDS"); output.writeInt(frame.length); output.write(frame); }
}
