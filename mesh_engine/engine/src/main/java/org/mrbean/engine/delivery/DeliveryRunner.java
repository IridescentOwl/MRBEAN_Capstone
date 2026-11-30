package org.mrbean.engine.delivery;
import org.mrbean.engine.records.Envelope;
import java.util.List;

/** One gateway upload pass, run on a background delivery thread after a verified probe. Store calls are short
 * owner-serialized operations; no database transaction is held across network IO. Partial acceptance retires
 * only receipted items; rejected and ambiguous items stay pending for idempotent retry with the same record ID. */
public final class DeliveryRunner {
    public interface Store { List<Envelope> pending(int limit); boolean receipt(Receipt receipt); void attempt(String id,String outcome); }
    public interface Availability { boolean fresh(); }
    public static final class Result {
        public int batches,accepted,rejected,ambiguous,newReceipts; public String stop="NOTHING_PENDING";
        public String summary() { return "batches="+batches+" accepted="+accepted+" newReceipts="+newReceipts+" rejected="+rejected+" ambiguous="+ambiguous+" stop="+stop; }
    }
    public static final int MAX_BATCHES=8;
    public static Result upload(DeliveryAdapter adapter,Store store,Availability availability) {
        Result result=new Result(); java.util.Set<String> tried=new java.util.HashSet<>();
        for(int batch=0;batch<MAX_BATCHES;batch++) {
            // Recheck the 90 s gateway window before every batch instead of trusting an old probe.
            if(!availability.fresh()) { result.stop="GATEWAY_STALE_RECHECK_NEXT_PROBE"; return result; }
            // Items rejected or ambiguous earlier in this cycle wait for the next fixed probe cycle.
            List<Envelope> pending=new java.util.ArrayList<>();
            for(Envelope e:store.pending(HttpDeliveryAdapter.MAX_BATCH+tried.size())) if(!tried.contains(e.id())&&pending.size()<HttpDeliveryAdapter.MAX_BATCH) pending.add(e);
            if(pending.isEmpty()) { result.stop=tried.isEmpty()?"NOTHING_PENDING":"REMAINING_ITEMS_RETRY_NEXT_CYCLE"; return result; }
            for(Envelope e:pending) tried.add(e.id());
            List<DeliveryAdapter.Item> items=adapter.upload(pending); result.batches++; boolean progress=false;
            for(DeliveryAdapter.Item item:items) {
                if(item.status==DeliveryAdapter.ItemStatus.ACCEPTED) { result.accepted++; if(store.receipt(item.receipt)) { result.newReceipts++; progress=true; } }
                else { if(item.status==DeliveryAdapter.ItemStatus.REJECTED) result.rejected++; else result.ambiguous++; store.attempt(item.recordId,item.reason); }
            }
            // No retired items means retrying now would resend the same batch; wait for the next fixed probe cycle.
            if(!progress) { result.stop="NO_PROGRESS_RETRY_NEXT_CYCLE"; return result; }
        }
        result.stop="BATCH_LIMIT_CONTINUE_NEXT_CYCLE"; return result;
    }
}
