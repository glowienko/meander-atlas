package com.meanderatlas;

import static com.meanderatlas.ArchitectureTestSupport.PRODUCTION_CLASSES;
import static com.meanderatlas.ArchitectureTestSupport.isProjectClass;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaCodeUnit;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Bean;
import org.springframework.web.bind.annotation.GetMapping;

class DeadCodeArchitectureTest {

    private static final Set<String> IGNORED_STANDARD_METHODS =
            Set.of("main", "equals", "hashCode", "toString");
    private static final Set<String> ENUM_GENERATED_METHODS = Set.of("values", "valueOf");
    private static final Set<String> FRAMEWORK_ENTRY_POINT_ANNOTATIONS =
            Set.of(
                    "GetMapping",
                    "PostMapping",
                    "PatchMapping",
                    "PutMapping",
                    "DeleteMapping",
                    "RequestMapping",
                    "ExceptionHandler",
                    "Bean",
                    "EventListener",
                    "ApplicationModuleListener",
                    "Scheduled",
                    "PostConstruct",
                    "PreDestroy");
    private static final int EXPECTED_DEAD_METHOD_VIOLATIONS = 1;

    @Test
    void productionMethodsAreCalledByProductionOrFrameworkEntryPoints() {
        methods().should(beCalledInProductionOrBeEntryPoint()).check(PRODUCTION_CLASSES);
    }

    @Test
    void deadCodeRuleRejectsUnusedProductionMethodsAndBridgeOnlyCalls() {
        JavaClasses syntheticClasses =
                new ClassFileImporter()
                        .importClasses(
                                SyntheticDeadCodeHolder.class,
                                SyntheticGenericBridgeInterface.class,
                                SyntheticBridgeDeadCodeImpl.class);
        var result =
                methods().should(beCalledInProductionOrBeEntryPoint()).evaluate(syntheticClasses);

        assertThat(result.hasViolation()).isTrue();
        assertThat(result.getFailureReport().getDetails())
                .hasSize(EXPECTED_DEAD_METHOD_VIOLATIONS + 2);
    }

    @Test
    void deadCodeRuleAcceptsContractsGenericOverridesMethodRefsRecordsAndAnnotations() {
        JavaClasses syntheticClasses =
                new ClassFileImporter()
                        .importClasses(
                                SyntheticConcreteTargetInterface.class,
                                SyntheticConcreteService.class,
                                SyntheticInterfaceTarget.class,
                                SyntheticInterfaceService.class,
                                SyntheticCleanComparable.class,
                                SyntheticRecord.class,
                                SyntheticCleanEntryPoint.class);
        var result =
                methods().should(beCalledInProductionOrBeEntryPoint()).evaluate(syntheticClasses);

        assertThat(result.hasViolation()).isFalse();
    }

    private static ArchCondition<JavaMethod> beCalledInProductionOrBeEntryPoint() {
        return new ArchCondition<>("be called in production code or be a framework entry point") {
            @Override
            public void check(JavaMethod method, ConditionEvents events) {
                if (isSkippableEntryPoint(method)
                        || hasDirectProductionUsage(method)
                        || hasSubtypeProductionUsage(method)
                        || implementsProductionContract(method)) {
                    return;
                }
                events.add(
                        SimpleConditionEvent.violated(
                                method,
                                method.getFullName()
                                        + " has no callers or references in production"));
            }
        };
    }

    private static boolean isSkippableEntryPoint(JavaMethod method) {
        JavaClass owner = method.getOwner();
        String name = method.getName();
        if (method.getModifiers().contains(JavaModifier.SYNTHETIC)
                || method.getModifiers().contains(JavaModifier.BRIDGE)
                || IGNORED_STANDARD_METHODS.contains(name)) {
            return true;
        }
        if (owner.isEnum() && ENUM_GENERATED_METHODS.contains(name)) {
            return true;
        }
        if (owner.isRecord()
                && method.getRawParameterTypes().isEmpty()
                && owner.tryGetField(name).isPresent()) {
            return true;
        }
        if (method.getAnnotations().stream()
                .anyMatch(annotation ->
                        FRAMEWORK_ENTRY_POINT_ANNOTATIONS.contains(
                                annotation.getRawType().getSimpleName()))) {
            return true;
        }
        return overridesExternalContract(method, owner);
    }

    private static Stream<JavaClass> ancestorsOf(JavaClass owner) {
        return Stream.concat(
                owner.getAllRawSuperclasses().stream(), owner.getAllRawInterfaces().stream());
    }

    private static boolean overridesExternalContract(JavaMethod method, JavaClass owner) {
        return ancestorsOf(owner)
                .filter(ancestor -> !isProjectClass(ancestor.getPackageName()))
                .anyMatch(ancestor -> findAncestorMethod(ancestor, method).isPresent());
    }

    private static boolean hasDirectProductionUsage(JavaMethod method) {
        return method.getCallsOfSelf().stream()
                        .anyMatch(call -> isExternalOrNonSelfLambdaCaller(method, call.getOrigin()))
                || method.getReferencesToSelf().stream()
                        .anyMatch(ref -> isExternalOrNonSelfLambdaCaller(method, ref.getOrigin()));
    }

    private static boolean isExternalOrNonSelfLambdaCaller(JavaMethod target, JavaCodeUnit origin) {
        if (origin.equals(target) || origin.getModifiers().contains(JavaModifier.BRIDGE)) {
            return false;
        }
        if (origin.getModifiers().contains(JavaModifier.SYNTHETIC)
                && origin.getOwner().equals(target.getOwner())
                && origin.getName().startsWith("lambda$" + target.getName() + "$")) {
            return false;
        }
        return true;
    }

    private static boolean hasSubtypeProductionUsage(JavaMethod method) {
        return method.getOwner().getAllSubclasses().stream()
                .map(subtype -> findOverridingMethod(subtype, method))
                .flatMap(Optional::stream)
                .anyMatch(DeadCodeArchitectureTest::hasDirectProductionUsage);
    }

    private static boolean implementsProductionContract(JavaMethod method) {
        return ancestorsOf(method.getOwner())
                .filter(ancestor -> isProjectClass(ancestor.getPackageName()))
                .map(ancestor -> findAncestorMethod(ancestor, method))
                .flatMap(Optional::stream)
                .anyMatch(DeadCodeArchitectureTest::hasDirectProductionUsage);
    }

    private static Optional<JavaMethod> findAncestorMethod(
            JavaClass ancestor, JavaMethod concreteMethod) {
        List<JavaClass> concreteParams = concreteMethod.getRawParameterTypes();
        String[] exactNames =
                concreteParams.stream().map(JavaClass::getName).toArray(String[]::new);
        Optional<JavaMethod> exact = ancestor.tryGetMethod(concreteMethod.getName(), exactNames);
        if (exact.isPresent()) {
            return exact;
        }
        return ancestor.getMethods().stream()
                .filter(candidate -> candidate.getName().equals(concreteMethod.getName()))
                .filter(candidate ->
                        parametersAssignable(candidate.getRawParameterTypes(), concreteParams))
                .findFirst();
    }

    private static Optional<JavaMethod> findOverridingMethod(
            JavaClass subtype, JavaMethod ancestorMethod) {
        List<JavaClass> ancestorParams = ancestorMethod.getRawParameterTypes();
        String[] exactNames =
                ancestorParams.stream().map(JavaClass::getName).toArray(String[]::new);
        Optional<JavaMethod> exact = subtype.tryGetMethod(ancestorMethod.getName(), exactNames);
        if (exact.isPresent()) {
            return exact;
        }
        return subtype.getMethods().stream()
                .filter(candidate -> candidate.getName().equals(ancestorMethod.getName()))
                .filter(candidate ->
                        parametersAssignable(ancestorParams, candidate.getRawParameterTypes()))
                .findFirst();
    }

    private static boolean parametersAssignable(
            List<JavaClass> ancestorParams, List<JavaClass> concreteParams) {
        if (ancestorParams.size() != concreteParams.size()) {
            return false;
        }
        for (int i = 0; i < ancestorParams.size(); i++) {
            if (!ancestorParams.get(i).isAssignableFrom(concreteParams.get(i).getName())) {
                return false;
            }
        }
        return true;
    }

    static class SyntheticDeadCodeHolder {

        String usedHelper() {
            return "ok";
        }

        public static void main(String[] args) {
            new SyntheticDeadCodeHolder().usedHelper();
        }

        void unusedHelper() {}
    }

    interface SyntheticGenericBridgeInterface<T> {
        String process(T value);
    }

    static class SyntheticBridgeDeadCodeImpl implements SyntheticGenericBridgeInterface<String> {
        @Override
        public String process(String value) {
            return value;
        }
    }

    interface SyntheticConcreteTargetInterface {
        String greet();
    }

    static class SyntheticConcreteService implements SyntheticConcreteTargetInterface {
        @Override
        public String greet() {
            return "hi";
        }
    }

    interface SyntheticInterfaceTarget {
        String ping();
    }

    static class SyntheticInterfaceService implements SyntheticInterfaceTarget {
        @Override
        public String ping() {
            return "pong";
        }
    }

    static final class SyntheticCleanComparable implements Comparable<SyntheticCleanComparable> {
        private final int rank;

        SyntheticCleanComparable(int rank) {
            this.rank = rank;
        }

        @Override
        public int compareTo(SyntheticCleanComparable other) {
            return Integer.compare(this.rank, other.rank);
        }
    }

    record SyntheticRecord(String label) {}

    static class SyntheticCleanEntryPoint {

        @GetMapping("/synthetic")
        List<String> handleRequest() {
            SyntheticConcreteService concrete = new SyntheticConcreteService();
            SyntheticInterfaceTarget iface = new SyntheticInterfaceService();
            SyntheticRecord rec = new SyntheticRecord(concrete.greet() + iface.ping());
            return Stream.of(rec.label()).map(SyntheticCleanEntryPoint::formatLabel).toList();
        }

        @Bean
        SyntheticCleanComparable comparableBean() {
            return new SyntheticCleanComparable(1);
        }

        private static String formatLabel(String value) {
            return value;
        }
    }
}
