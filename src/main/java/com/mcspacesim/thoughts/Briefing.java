package com.mcspacesim.thoughts;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import static com.mcspacesim.thoughts.Notebook.require;

/**
 * A complete, read-only replacement for ONE reader. Ids are opaque and stable within a scope.
 * A publisher must rotate the scope for a new campaign, and allocate a fresh id for a new meaning.
 * No client edits, marks or reply channel are part of this contract.
 */
public record Briefing(String scope, String peopleTitle, String plansTitle, String primaryLabel,
                       String secondaryLabel, List<Subject> people, List<Plan> plans) {
    public static final Briefing EMPTY = new Briefing("", "", "", "", "", List.of(), List.of());
    public Briefing {
        people = List.copyOf(people);
        plans = List.copyOf(plans);
        require(people.size() <= 30 && plans.size() <= 3, "资料数量超限");
        if (scope.isEmpty()) require(people.isEmpty() && plans.isEmpty(), "资料缺少范围");
        else key(scope);
        label(peopleTitle, !people.isEmpty());
        label(plansTitle, !plans.isEmpty());
        label(primaryLabel, !plans.isEmpty());
        label(secondaryLabel, !plans.isEmpty());
        Set<String> subjects = new HashSet<>(), routes = new HashSet<>();
        for (Subject person : people) require(subjects.add(person.id), "重复的资料编号");
        for (Plan plan : plans) require(routes.add(plan.id), "重复的方案编号");
    }
    private static void label(String text, boolean required) {
        require(text.length() <= 24 && (!required || !text.isBlank()), "资料栏标题无效");
    }
    private static void key(String id) {
        require(id.matches("[a-zA-Z0-9._-]{1,48}"), "无效的资料编号");
    }
    private static void check(String id, String title, String text) {
        key(id);
        require(!title.isBlank() && title.length()<=64 && text.length()<=512, "资料内容无效");
    }
    public record Subject(String id, String title, String text) {
        public Subject { check(id,title,text); require(!text.isBlank(),"资料为空"); }
        @Override public String toString(){return "Subject[private]";}
    }
    public record Plan(String id, String title, String text, List<Step> steps) {
        public Plan {
            check(id,title,text);
            steps = List.copyOf(steps);
            require(steps.size() <= 16, "条件数量超限");
            var remaining = new HashSet<String>();
            for (var step:steps) require(remaining.add(step.id), "重复的条件编号");
            for (var step:steps) require(remaining.containsAll(step.after), "前置条件不存在");
            // Accept forward references, but never hand a cyclic graph to the editor.
            while (!remaining.isEmpty()) {
                int count = remaining.size();
                for (var step:steps)
                    if (step.after.stream().noneMatch(remaining::contains)) remaining.remove(step.id);
                require(remaining.size()<count, "前置条件不能构成循环");
            }
        }
        @Override public String toString(){return "Plan[private]";}
    }
    public record Step(String id, String text, List<String> after) {
        public Step {
            key(id);
            after = List.copyOf(after);
            require(!text.isBlank() && text.length()<=128 && after.size()<=15
                && new HashSet<>(after).size()==after.size(), "条件内容或连线无效");
        }
        @Override public String toString(){return "Step[private]";}
    }
    @Override public String toString(){return "Briefing[private]";}
}
