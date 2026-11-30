package org.mrbean.client;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** JSON-over-HTTP client for the MRBEAN server's /api endpoints (login, grant, rescuer views).
 * The engine's automatic upload does NOT go through here: it uses its own signed /mrbean/v1 contract. */
public final class ServerClient {
    public static final class Response {
        public final int status; public final String body;
        public Response(int status,String body) { this.status=status; this.body=body; }
        public boolean ok() { return status>=200&&status<300; }
    }
    public interface Transport { Response send(String method,String url,String bearer,String jsonBody) throws IOException; }
    private final String base; private final Transport transport;
    /** base = server root, e.g. http://192.168.1.20:8080 (no trailing /api). */
    public ServerClient(String base,Transport transport) {
        if(base==null||!base.matches("https?://[^\\s]{1,200}")) throw new IllegalArgumentException("SERVER_URL_INVALID");
        this.base=base.endsWith("/")?base.substring(0,base.length()-1):base; this.transport=transport;
    }
    public ServerClient(String base) { this(base,ServerClient::http); }
    public String base() { return base; }
    public Response post(String path,String bearer,String json) throws IOException { return transport.send("POST",base+path,bearer,json); }
    public Response get(String path,String bearer) throws IOException { return transport.send("GET",base+path,bearer,null); }
    public Response put(String path,String bearer,String json) throws IOException { return transport.send("PUT",base+path,bearer,json); }

    static Response http(String method,String url,String bearer,String json) throws IOException {
        HttpURLConnection connection=(HttpURLConnection)new URL(url).openConnection();
        try {
            connection.setConnectTimeout(10000); connection.setReadTimeout(20000); connection.setUseCaches(false); connection.setInstanceFollowRedirects(false);
            connection.setRequestMethod(method); connection.setRequestProperty("Accept","application/json");
            if(bearer!=null) connection.setRequestProperty("Authorization","Bearer "+bearer);
            if(json!=null) {
                // Buffered, not fixed-length streaming: in streaming mode the JDK hides the body of a 401 to a POST,
                // and the app would lose the server's error code (e.g. INVALID_CREDENTIALS). Bodies are small.
                byte[] body=json.getBytes(StandardCharsets.UTF_8); connection.setDoOutput(true); connection.setRequestProperty("Content-Type","application/json");
                try(OutputStream out=connection.getOutputStream()) { out.write(body); }
            }
            int status=connection.getResponseCode(); InputStream in=status>=400?connection.getErrorStream():connection.getInputStream();
            return new Response(status,in==null?"":read(in,1<<22));
        } finally { connection.disconnect(); }
    }
    private static String read(InputStream in,int maximum) throws IOException {
        try(InputStream input=in) { ByteArrayOutputStream out=new ByteArrayOutputStream(); byte[] block=new byte[8192]; int n; while((n=input.read(block))!=-1) { if(out.size()+n>maximum) throw new IOException("RESPONSE_TOO_LARGE"); out.write(block,0,n); } return new String(out.toByteArray(),StandardCharsets.UTF_8); }
    }
}
