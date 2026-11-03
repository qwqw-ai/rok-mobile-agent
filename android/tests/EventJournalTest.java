import com.rok.mobileagent.diagnostics.EventJournal;

public final class EventJournalTest {
    public static void main(String[] args) {
        String log="";
        for(int i=0; i<30; i++) log=EventJournal.append(log,1000L*i,
                "screen"+i,"reason");
        String[] lines=log.split("\n");
        if(lines.length!=EventJournal.MAX_ENTRIES)throw new AssertionError("Journal overflow");
        if(!lines[0].contains("screen29"))throw new AssertionError("Ordering wrong");
        if(lines[0].contains("\n"))throw new AssertionError("Newline in entry");
        System.out.println("EventJournal: bounded log passed");
    }
}
