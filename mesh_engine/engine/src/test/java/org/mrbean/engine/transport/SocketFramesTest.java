package org.mrbean.engine.transport;
import org.junit.Test;
import static org.junit.Assert.*;
import java.io.*;
import java.net.*;
import java.util.*;
public final class SocketFramesTest {
    @Test public void partialReadsPreserveExistingFraming() throws Exception {
        byte[] body=new byte[8192]; new Random(1).nextBytes(body); ByteArrayOutputStream bytes=new ByteArrayOutputStream(); DataOutputStream out=new DataOutputStream(bytes);
        for(byte[] frame:Frames.split(1,body,512)) SocketFrames.write(out,frame);
        InputStream partial=new FilterInputStream(new ByteArrayInputStream(bytes.toByteArray())) { public int read(byte[] b,int offset,int length) throws IOException {return super.read(b,offset,Math.min(length,3));} };
        DataInputStream input=new DataInputStream(partial); Frames.Receiver receiver=new Frames.Receiver(); byte[] result=null;
        while(input.available()>0) { byte[] message=receiver.accept(SocketFrames.read(input),0); if(message!=null) result=message; } assertArrayEquals(body,result);
    }
    @Test public void truncationAndOversizeDoNotAllocateUnboundedFrames() throws Exception { assertThrows(EOFException.class,()->SocketFrames.read(new DataInputStream(new ByteArrayInputStream(new byte[]{0,0,0,20,1})))); assertThrows(IOException.class,()->SocketFrames.read(new DataInputStream(new ByteArrayInputStream(new byte[]{127,127,127,127})))); }
    @Test public void realSocketTimeoutAndCancellationUnblockRead() throws Exception {
        try(ServerSocket server=new ServerSocket(0,1,InetAddress.getLoopbackAddress()); Socket client=new Socket(InetAddress.getLoopbackAddress(),server.getLocalPort()); Socket accepted=server.accept()) {
            accepted.setSoTimeout(250); DataInputStream input=new DataInputStream(accepted.getInputStream()); assertThrows(SocketTimeoutException.class,()->SocketFrames.read(input)); client.close(); assertThrows(EOFException.class,()->SocketFrames.read(input));
        }
    }
    @Test public void transportKeysSeparateContactsButNotRecordIdentity() { Peer ble=new Peer("id","session1",true),wifi=new Peer("id","session2",true,"WIFI_DIRECT"); assertNotEquals(ble.key(),wifi.key()); assertEquals(ble.id,wifi.id); }
    @Test public void partialSocketPrefixHasItsOwnFixedDeadline() throws Exception {
        try(ServerSocket server=new ServerSocket(0,1,InetAddress.getLoopbackAddress()); Socket client=new Socket(InetAddress.getLoopbackAddress(),server.getLocalPort()); Socket accepted=server.accept()) {
            client.getOutputStream().write(0); client.getOutputStream().flush(); DataInputStream input=new DataInputStream(accepted.getInputStream());
            assertThrows(SocketTimeoutException.class,()->SocketFrames.read(accepted,input,100));
        }
    }
}
