import com.rok.mobileagent.decision.TaskPlanner;
import com.rok.mobileagent.vision.ScreenDecisionEngine;

public final class TaskPlannerTest {
    public static void main(String[] args) {
        for (ScreenDecisionEngine.Kind type : ScreenDecisionEngine.Kind.values()) {
            ScreenDecisionEngine.Decision screen = new ScreenDecisionEngine.Decision(
                    type,type==ScreenDecisionEngine.Kind.BUILDING?"РАТУША":"",
                    type.name(),"test", .975f);
            TaskPlanner.Plan plan = TaskPlanner.plan(screen);
            if (plan.task.isEmpty() || plan.evidenceNeeded.isEmpty()
                    || plan.status.isEmpty()) throw new AssertionError(type.name());
            if (!plan.status.equals("ЗАБЛОКИРОВАНО")
                    && !plan.status.equals("ТРЕБУЕТ ПРОВЕРКИ"))
                throw new AssertionError("Unexpected automatic action");
        }
        System.out.println("TaskPlanner: read-only safety cases passed");
    }
}
