package com.mcspacesim.thoughts;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static com.mcspacesim.thoughts.Briefing.*;

class BriefingDeskTest {
    @TempDir Path game;
    final UUID owner=UUID.randomUUID();
    final Subject who=new Subject("p","secret-name","secret-impression");
    final Plan plan=new Plan("a","secret-title","secret-outline",List.of(
        new Step("finish","secret-step",List.of("begin")),new Step("begin","secret-before",List.of())));
    final Briefing all=new Briefing("run1","资料","方向","首选","备选",List.of(who),List.of(plan));
    NotebookStore store(){return new NotebookStore(game,owner,"server:solo\npublication:"+all.scope());}

    @Test void keepsOnlyTheReadersWorkEvenInBackups() throws Exception {
        var s=store(); var d=BriefingDesk.open(all,s);
        d.note("p","自行判断");
        var p=d.book().pages.values().iterator().next();
        var first=p.cells.get("@begin");
        assertTrue(d.fixed(p) && d.fixed(first));
        assertEquals("secret-outline",d.description(p));
        assertTrue(first.x<p.cells.get("@finish").x);
        first.done=true; first.move(16,-72);
        p.edges.clear();
        var custom=p.add("检查现场","",true,30,20);
        p.link(custom.id,first.id,"我的依据");
        d.choose(true,p);
        var draft=d.book().create(Notebook.Kind.DECISION,"独立方案");
        d.choose(false,draft);
        assertThrows(IllegalArgumentException.class,()->d.choose(false,p));
        d.save(s);d.save(s);
        try(var files=Files.list(game.resolve("thoughts/notebooks"))){
            var paths=files.toList();
            assertEquals(2,paths.size());
            for(Path path:paths){
                String text=Files.readString(path);
                assertFalse(text.contains("secret-"));
                assertTrue(text.contains("检查现场") && text.contains("自行判断"));
            }
        }
        var resumed=BriefingDesk.open(all,store());
        assertEquals("自行判断",resumed.note("p"));
        var r=resumed.selected(true);
        assertEquals("secret-title",r.title);
        assertTrue(r.cells.get(first.id).done);
        assertEquals(-72,r.cells.get(first.id).y);
        assertEquals("secret-before",r.cells.get(first.id).text);
        assertEquals(p.edges,r.edges);
        assertEquals("独立方案",resumed.selected(false).title);
        resumed.choose(true,null);resumed.choose(false,null);
        resumed.choose(true,resumed.book().pages.get(draft.id));
        assertNull(resumed.selected(false));
        assertEquals("独立方案",resumed.selected(true).title);
    }
    @Test void revocationRetainsOnlyPersonalWorkWithoutLeakingPlans() throws Exception {
        var s=store();var d=BriefingDesk.open(all,s);
        var p=d.book().create(Notebook.Kind.DECISION,"另一个草案");
        d.choose(false,p);d.save(s);
        var privateOnly=new Briefing("run1","资料","","","",List.of(who),List.of());
        var reduced=BriefingDesk.open(privateOnly,s);
        assertNull(reduced.selected(false)); assertTrue(reduced.book().pages.isEmpty());
        assertThrows(IllegalArgumentException.class,()->reduced.choose(true,p));
        reduced.note("p","更新判断");reduced.save(s);
        var restored=BriefingDesk.open(all,s);
        assertEquals("更新判断",restored.note("p"));
        assertEquals(p.id,restored.selected(false).id);
        restored.book().remove(restored.selected(false));restored.save(s);
        assertNull(BriefingDesk.open(all,s).selected(false));
        for(var other:List.of(new NotebookStore(game,owner,"server:solo\npublication:run2"),
                new NotebookStore(game,UUID.randomUUID(),"server:solo\npublication:run1"))) {
            assertEquals("",BriefingDesk.open(all,other).note("p"));
        }
    }
    @Test void damagedJournalDoesNotBlockSeparatePrivateNotes() throws Exception {
        var ordinary=new NotebookStore(game,owner,"server:solo");
        ordinary.save(ordinary.load());
        Path damaged;
        try(var files=Files.list(game.resolve("thoughts/notebooks"))){
            damaged=files.findFirst().orElseThrow();
        }
        Files.writeString(damaged,"{");
        assertThrows(IOException.class,ordinary::load);
        var s=store();
        var reader=BriefingDesk.open(all,s);
        assertEquals("secret-title",reader.book().pages.get("@a").title);
        reader.note("p","新的笔记");
        assertThrows(IOException.class,()->ordinary.save(new Notebook()));
        reader.save(s);
        assertEquals("新的笔记",BriefingDesk.open(all,store()).note("p"));
        assertEquals("{",Files.readString(damaged));
    }
    @Test void retryAfterWriteFailureHonorsWithdrawalAndScope() throws Exception {
        var s=store();var d=BriefingDesk.open(all,s);
        d.note("p","检查记录");
        var chosen=d.book().pages.get("@a");
        chosen.cells.get("@begin").done=true;
        d.choose(true,chosen);
        d.choose(false,d.book().create(Notebook.Kind.DECISION,"其他办法"));
        // An unopened store is write-protected.
        assertThrows(IOException.class,()->d.save(store()));
        var pending=d.pending();
        assertThrows(IllegalArgumentException.class,()->pending.resume(Briefing.EMPTY));
        var other=new Briefing("run2","资料","","","",List.of(who),List.of());
        assertThrows(IllegalArgumentException.class,()->pending.resume(other));
        var reduced=pending.resume(new Briefing("run1","资料","","","",List.of(who),List.of()));
        assertEquals("检查记录",reduced.note("p"));
        assertTrue(reduced.book().pages.isEmpty());
        assertNull(reduced.selected(true));assertNull(reduced.selected(false));
        pending.save(s);
        try(var files=Files.list(game.resolve("thoughts/notebooks"))){
            assertFalse(Files.readString(files.findFirst().orElseThrow()).contains("secret-"));
        }
        var restored=BriefingDesk.open(all,store());
        assertTrue(restored.selected(true).cells.get("@begin").done);
        assertEquals("其他办法",restored.selected(false).title);
    }
    @Test void unsavedDraftCanStayOnlyForAnUnchangedVisibleSubject(){
        var d=new BriefingDesk(new Briefing("run1","资料","","","",List.of(who),List.of()));
        assertTrue(d.canKeepDraft(all,who));
        assertFalse(d.canKeepDraft(Briefing.EMPTY,who));
        assertFalse(d.canKeepDraft(new Briefing("run1","","方向","首选","备选",List.of(),List.of(plan)),who));
        var changed=new Subject(who.id(),who.title(),"修订");
        assertFalse(d.canKeepDraft(new Briefing("run1","资料","","","",List.of(changed),List.of()),who));
        assertFalse(d.canKeepDraft(new Briefing("run2","资料","","","",List.of(who),List.of()),who));
        assertEquals("",d.note("p"));
    }
    @Test void rejectMalformedGraphsAndUnknownSubjects(){
        assertThrows(IllegalArgumentException.class,()->new Plan("a","a","",List.of(new Step("a","a",List.of("b")))));
        assertThrows(IllegalArgumentException.class,()->new Plan("a","a","",List.of(
            new Step("a","a",List.of("b")),new Step("b","b",List.of("a")))));
        assertThrows(IllegalArgumentException.class,()->new Briefing("a","t","","","",List.of(who,who),List.of()));
        assertThrows(IllegalArgumentException.class,()->new BriefingDesk(all).note("unknown","x"));
        assertThrows(IllegalArgumentException.class,()->new BriefingDesk(all).note("p","x".repeat(1025)));
        assertFalse(all.toString().contains("secret"));
        assertFalse(plan.toString().contains("secret"));
    }
}
