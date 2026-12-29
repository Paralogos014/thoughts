package com.mcspacesim.thoughts;

import com.google.gson.Gson;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static com.mcspacesim.thoughts.Notebook.Kind.*;
import static org.junit.jupiter.api.Assertions.*;

class ForgetTest {
    @TempDir Path game;
    private final UUID reader=UUID.randomUUID();

    @Test void previewLeavesEverythingIntactAndConfirmClearsOnlyMatchingReferences() throws Exception {
        var store=new NotebookStore(game,reader,"local:one");
        var book=store.load();
        var source=book.create(TIMER,"交接");
        var sameTitle=book.create(TIMER,"交接");
        source.remind(1000,1);
        sameTitle.remind(1000,2);
        var a=source.add("A","",true,0,0);
        var b=source.add("B","",false,0,0);
        source.link(a.id,b.id,"原页");
        var tree=book.create(DECISION,"保留分支");
        var first=book.reference(tree,source,0,0);
        first.edit("独立引用批注","",true);
        var second=book.reference(tree,source,3,2);
        var other=book.reference(tree,sameTitle,8,9);
        var kept=tree.add("独立行动","",true,3,4);
        kept.done=true;
        tree.link(first.id,second.id,"两个引用之间的线只计一次");
        tree.link(second.id,kept.id,"关联");
        tree.link(other.id,kept.id,"不动");
        var parallel=book.create(DECISION,"第二棵树");
        book.reference(parallel,source,0,0);
        var json=new Gson();
        var before=json.toJson(book);
        var preview=book.previewForget(source,null);
        assertEquals(2,preview.cells());
        assertEquals(3,preview.references());
        assertEquals(2,preview.decisions());
        assertEquals(3,preview.links());
        assertTrue(preview.reminder());
        assertEquals(before,json.toJson(book));
        assertSame(source,book.due(150000));
        book.forget(preview);
        assertEquals(0,source.dueAt);
        assertThrows(IllegalArgumentException.class,()->book.forget(preview));
        assertSame(sameTitle,book.due(150000));
        assertEquals(List.of(other,kept),List.copyOf(tree.cells.values()));
        assertEquals(List.of(new Notebook.Edge(other.id,kept.id,"不动")),tree.edges);
        assertTrue(parallel.cells.isEmpty());
        assertTrue(kept.done);
        book.validate();
        store.save(book);
        var reopened=store.load();
        assertFalse(reopened.pages.containsKey(source.id));
        assertEquals(sameTitle.id,reopened.due(150000).id);
        assertEquals(3,reopened.pages.size());
        assertFalse(json.toJson(reopened).contains("独立引用批注"));
    }

    @Test void forgettingACardThenTheDecisionNeverConsumesTheSourceOrOtherTrees() {
        var book=new Notebook();
        var source=book.create(NOTE,"来源");
        var draft=book.create(DECISION,"草稿");
        var first=book.reference(draft,source,0,0);
        var second=book.reference(draft,source,2,0);
        draft.link(second.id,first.id,"测试");
        var other=book.create(DECISION,"保留");
        var preserved=book.reference(other,source,0,0);
        var card=book.previewForget(draft,first);
        assertEquals(1,card.links());
        assertEquals(0,card.references());
        book.forget(card);
        assertTrue(draft.edges.isEmpty());
        assertEquals(List.of(second),List.copyOf(draft.cells.values()));
        book.forget(book.previewForget(draft,null));
        assertEquals(List.of(source,other),List.copyOf(book.pages.values()));
        assertSame(preserved,other.cells.get(preserved.id));
        book.validate();
    }

    @Test void ordinaryCopiesAreLocalAndTheJournalIsIndependent() throws Exception {
        var alice=new NotebookStore(game,reader,"server:a");
        var bob=new NotebookStore(game,UUID.randomUUID(),"server:a");
        var other=new NotebookStore(game,reader,"server:b");
        var book=alice.load();
        book.recording=true;
        book.record("原始日志");
        var listening=book.create(LISTEN,"聆听");
        listening.origin="server:delivery";
        var memory=book.create(MEMORY,"回忆");
        memory.add("原始日志","",false,0,0);
        alice.save(book);
        bob.load();bob.save(book);
        other.load();other.save(book);
        var answer=book.previewForget(listening,null);
        assertThrows(IllegalArgumentException.class,()->other.load().forget(answer));
        book.forget(answer);
        book.forget(book.previewForget(memory,null));
        alice.save(book);
        assertEquals(List.of("原始日志"),alice.load().journal);
        assertTrue(alice.load().pages.isEmpty());
        assertEquals(2,bob.load().pages.size());
        assertEquals(2,other.load().pages.size());
    }

    @Test void changedDependenciesAndStaleCellRejectTheOldConfirmation() {
        var book=new Notebook();
        var page=book.create(NOTE,"记录");
        var task=page.add("维修","",true,0,0);
        var erasePage=book.previewForget(page,null);
        var tree=book.create(DECISION,"决策");
        var ref=book.reference(tree,page,0,0);
        assertThrows(IllegalArgumentException.class,()->book.forget(erasePage));
        assertThrows(IllegalArgumentException.class,()->book.previewForget(tree,task));
        assertTrue(tree.cells.containsKey(ref.id));
        var eraseCard=book.previewForget(page,task);
        page.remove(task.id);
        assertThrows(IllegalArgumentException.class,()->book.forget(eraseCard));
        assertTrue(book.pages.containsKey(page.id));
    }

    private Briefing briefing(String scope) {
        return new Briefing(scope,"原文","方案","首选","备选",
                List.of(new Briefing.Subject("a","甲","原始印象")),
                List.of(new Briefing.Plan("p","预设","原始说明",List.of(
                        new Briefing.Step("first","预设条件",List.of())))));
    }
    private NotebookStore privateStore(String scope) {
        return new NotebookStore(game,reader,"server:a\npublication:"+scope);
    }

    @Test void batchForgetNeverClearsPrivatePlanSelectionOrPartiallyErasesMixedSelections() throws Exception {
        var store=privateStore("one");
        var desk=BriefingDesk.open(briefing("one"),store);
        var book=desk.book();
        var plan=book.pages.get("@p");
        desk.choose(true,plan);
        var a=plan.add("检查","",true,0,0);
        var b=plan.add("完成","",true,170,0);
        plan.link("@first",a.id,"开始");
        plan.link(a.id,b.id,"结束");
        assertThrows(IllegalArgumentException.class,()->book.previewForgetSelection(plan,plan.cells.values()));
        assertEquals(3,plan.cells.size());
        desk.forget(book.previewForgetSelection(plan,List.of(a,b)));
        assertSame(plan,desk.selected(true));
        assertTrue(plan.edges.isEmpty());
        desk.save(store);
        var reopened=BriefingDesk.open(briefing("one"),store);
        assertEquals(List.of("@first"),List.copyOf(reopened.selected(true).cells.keySet()));
    }

    @Test void privateDraftAndPersonalNoteAreScopedAndNeverRemovePrewrittenSteps() throws Exception {
        var current=privateStore("one");
        var desk=BriefingDesk.open(briefing("one"),current);
        var book=desk.book();
        var fixed=book.pages.get("@p");
        var step=fixed.cells.get("@first");
        var personal=fixed.add("私人判断","",true,3,4);
        fixed.link(step.id,personal.id,"依据");
        desk.note("a","我的批注");
        var draft=book.create(DECISION,"个人草稿");
        desk.choose(true,draft);
        desk.choose(false,fixed);
        desk.save(current);
        assertThrows(IllegalArgumentException.class,()->book.previewForget(fixed,null));
        assertThrows(IllegalArgumentException.class,()->book.previewForget(fixed,step));
        assertThrows(IllegalArgumentException.class,()->fixed.remove(step.id));
        assertThrows(IllegalArgumentException.class,()->book.remove(fixed));
        var eraseDraft=book.previewForget(draft,null);
        var eraseNote=desk.previewForgetNote("a");
        var second=BriefingDesk.open(briefing("two"),privateStore("two"));
        second.note("a","另一场");
        assertThrows(IllegalArgumentException.class,()->second.forgetNote(eraseNote));
        assertThrows(IllegalArgumentException.class,()->second.forget(eraseDraft));
        assertEquals("另一场",second.note("a"));
        desk.forget(book.previewForget(fixed,personal));
        desk.forget(eraseDraft);
        desk.forgetNote(eraseNote);
        assertNull(desk.selected(true));
        assertSame(fixed,desk.selected(false));
        desk.save(current);
        var restored=BriefingDesk.open(briefing("one"),privateStore("one"));
        assertNull(restored.selected(true));
        assertEquals("",restored.note("a"));
        assertEquals(1,restored.book().pages.size());
        assertEquals("预设条件",restored.selected(false).cells.get("@first").text);
        assertEquals(1,restored.selected(false).cells.size());
        assertTrue(restored.selected(false).edges.isEmpty());
    }

    @Test void publisherMayWithdrawAPresetStepWithoutErasingTheReadersOwnCards() throws Exception {
        var store=privateStore("one");
        var source=briefing("one");
        var desk=BriefingDesk.open(source,store);
        var page=desk.book().pages.get("@p");
        var comment=page.add("我的判断","",true,2,2);
        comment.done=true;
        page.link("@first",comment.id,"依据");
        desk.save(store);
        var updated=new Briefing("one","原文","方案","首选","备选",source.people(),
                List.of(new Briefing.Plan("p","预设","修订说明",List.of(
                        new Briefing.Step("second","修订条件",List.of())))));
        var reopened=BriefingDesk.open(updated,store);
        var revised=reopened.book().pages.get("@p");
        assertFalse(revised.cells.containsKey("@first"));
        assertTrue(revised.edges.isEmpty());
        assertTrue(revised.cells.get(comment.id).done);
        assertEquals("修订条件",revised.cells.get("@second").text);
        assertThrows(IllegalArgumentException.class,()->revised.remove("@second"));
        reopened.book().validate();
    }

    @Test void changesAndWithdrawalInvalidateConfirmationWithoutDroppingPersonalEdits() throws Exception {
        var store=privateStore("one");
        var old=BriefingDesk.open(briefing("one"),store);
        old.note("a","改之前");
        var note=old.previewForgetNote("a");
        old.note("a","改之后");
        assertThrows(IllegalArgumentException.class,()->old.forgetNote(note));
        var draft=old.book().create(DECISION,"我写的方案");
        var before=old.book().previewForget(draft,null);
        old.save(store);
        var withdrawn=BriefingDesk.open(new Briefing("one","人物","","","",
                briefing("one").people(),List.of()),store);
        assertThrows(IllegalArgumentException.class,()->withdrawn.forget(before));
        withdrawn.save(store);
        var restored=BriefingDesk.open(briefing("one"),store);
        assertThrows(IllegalArgumentException.class,()->restored.forget(before));
        assertEquals("改之后",restored.note("a"));
        assertTrue(restored.book().pages.containsKey(draft.id));
    }
}
