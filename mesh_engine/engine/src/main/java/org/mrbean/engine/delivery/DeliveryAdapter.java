package org.mrbean.engine.delivery;
import org.mrbean.engine.records.Envelope;
import java.util.List;

/** External MRBEAN delivery boundary (I3 OPEN). Implementations never throw: every outcome is classified.
 * Network unavailability, service unavailability, authorization rejection and ingestion rejection stay distinct. */
public interface DeliveryAdapter {
    enum ProbeOutcome { SUCCESS, NETWORK_UNAVAILABLE, SERVICE_UNAVAILABLE, AUTH_REJECTED, TIMEOUT, NOT_CONFIGURED }
    /** ACCEPTED requires a receipt valid under the pinned ingest key. AMBIGUOUS: the server may or may not have stored it. */
    enum ItemStatus { ACCEPTED, REJECTED, AMBIGUOUS }
    final class Item {
        public final String recordId,contentHash,reason; public final ItemStatus status; public final Receipt receipt;
        public Item(String recordId,String contentHash,ItemStatus status,String reason,Receipt receipt) {
            if(status==ItemStatus.ACCEPTED&&receipt==null) throw new IllegalArgumentException("ACCEPTED_REQUIRES_RECEIPT");
            this.recordId=recordId; this.contentHash=contentHash; this.status=status; this.reason=reason; this.receipt=receipt;
        }
    }
    ProbeOutcome probe();
    List<Item> upload(List<Envelope> batch);
}
