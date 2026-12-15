package com.meanderatlas;

import static com.meanderatlas.ArchitectureTestSupport.BASE_PACKAGE;
import static com.meanderatlas.ArchitectureTestSupport.BASE_PACKAGE_PREFIX;
import static com.meanderatlas.ArchitectureTestSupport.PRODUCTION_CLASSES;
import static com.meanderatlas.ArchitectureTestSupport.TEST_CLASSES;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.constructors;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.fields;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;

import com.meanderatlas.atlas.domain.AtlasHealthRepository;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.AccessTarget.CodeUnitCallTarget;
import com.tngtech.archunit.core.domain.JavaCall;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaConstructor;
import com.tngtech.archunit.core.domain.JavaField;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.JavaType;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.lang.annotation.Annotation;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.ApplicationModule;

class RuntimeSafetyArchitectureTest {

    private static final String MOCKITO_PACKAGE = "org.mockito..";
    private static final String[] FORBIDDEN_STACK_PACKAGES = {
        "com.fasterxml.jackson..",
        "org.springframework.lang..",
        "jakarta.persistence..",
        "org.springframework.data..",
        "org.springframework.jdbc.core.simple..",
        "org.locationtech.jts..",
        "org.springframework.web.reactive..",
        "io.github.resilience4j.."
    };
    private static final String[] FORBIDDEN_TEST_PACKAGES = {
        "com.fasterxml.jackson..", "org.springframework.lang..", "io.github.resilience4j.."
    };
    private static final String JAVA_TIME_PACKAGE = "java.time";
    private static final String PACKAGE_INFO_SIMPLE_NAME = "package-info";
    private static final Set<String> MUTABLE_COLLECTION_TYPE_NAMES =
            Set.of(
                    ArrayList.class.getName(),
                    LinkedList.class.getName(),
                    HashSet.class.getName(),
                    LinkedHashSet.class.getName(),
                    TreeSet.class.getName(),
                    HashMap.class.getName(),
                    LinkedHashMap.class.getName(),
                    TreeMap.class.getName());
    private static final Set<String> FORBIDDEN_THREAD_MEMBERS =
            Set.of(
                    "sleep",
                    "ofVirtual",
                    "ofPlatform",
                    "startVirtualThread",
                    JavaConstructor.CONSTRUCTOR_NAME);
    private static final DescribedPredicate<JavaCall<?>> BLOCKING_THREADING_OR_SYSTEM_CLOCK =
            DescribedPredicate.describe(
                    "Thread.sleep/TimeUnit.sleep/Object.wait, raw Thread creation, Executors"
                            + " factories, or Clock-less now()",
                    call -> isBlockingThreadingOrSystemClock(call.getTarget()));
    private static final int EXPECTED_BLOCKING_VIOLATIONS = 13;
    private static final int EXPECTED_SLEEP_VIOLATIONS = 3;
    private static final DescribedPredicate<JavaCall<?>> SLEEP_CALL =
            DescribedPredicate.describe(
                    "Thread.sleep or TimeUnit.sleep",
                    call -> {
                        CodeUnitCallTarget target = call.getTarget();
                        String ownerName = target.getOwner().getName();
                        return (ownerName.equals(Thread.class.getName())
                                        || ownerName.equals(TimeUnit.class.getName()))
                                && target.getName().equals("sleep");
                    });
    private static final DescribedPredicate<JavaClass> EXCLUDING_RULE_FIXTURES =
            DescribedPredicate.describe(
                    "types outside this rule's own fixtures",
                    javaClass ->
                            !javaClass
                                    .getName()
                                    .startsWith(
                                            RuntimeSafetyArchitectureTest.class.getName() + "$"));

    @Test
    void productionCodeUsesPinnedBoot4StackOnly() {
        noClasses()
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage(FORBIDDEN_STACK_PACKAGES)
                .check(PRODUCTION_CLASSES);
    }

    @Test
    void testsUsePinnedJacksonJSpecifyAndNoResilience4j() {
        noClasses()
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage(FORBIDDEN_TEST_PACKAGES)
                .check(TEST_CLASSES);
    }

    @Test
    void everyProductionPackageDeclaresNullMarked() {
        assertThat(packagesMissingAnnotation(PRODUCTION_CLASSES, NullMarked.class)).isEmpty();
    }

    @Test
    void nullMarkedPackageRuleRejectsUnannotatedPackage() {
        JavaClasses syntheticClasses =
                new ClassFileImporter().importClasses(SyntheticUnannotated.class);
        assertThat(packagesMissingAnnotation(syntheticClasses, NullMarked.class))
                .containsExactly(BASE_PACKAGE);
    }

    @Test
    void everyTopLevelModuleDeclaresApplicationModule() {
        assertThat(topLevelModulesMissingAnnotation(PRODUCTION_CLASSES)).isEmpty();
    }

    @Test
    void applicationModuleRuleRejectsUnannotatedModule() {
        JavaClasses syntheticClasses =
                new ClassFileImporter().importClasses(AtlasHealthRepository.class);
        assertThat(topLevelModulesMissingAnnotation(syntheticClasses))
                .containsExactly(BASE_PACKAGE_PREFIX + "atlas");
    }

    @Test
    void productionCodeEmbracesImmutableCollections() {
        fields().should(notHaveMutableCollectionType()).check(PRODUCTION_CLASSES);
        methods().should(notExposeMutableCollectionTypes()).check(PRODUCTION_CLASSES);
        constructors().should(notAcceptMutableCollectionTypes()).check(PRODUCTION_CLASSES);
    }

    @Test
    void immutabilityRuleRejectsMutableCollectionsInFieldsParamsAndReturnsButAllowsLocals() {
        JavaClasses mutableClasses =
                new ClassFileImporter().importClasses(SyntheticMutableHolder.class);
        var fieldResult = fields().should(notHaveMutableCollectionType()).evaluate(mutableClasses);
        var methodResult =
                methods().should(notExposeMutableCollectionTypes()).evaluate(mutableClasses);
        var constructorResult =
                constructors().should(notAcceptMutableCollectionTypes()).evaluate(mutableClasses);

        assertThat(fieldResult.hasViolation()).isTrue();
        assertThat(fieldResult.getFailureReport().getDetails()).hasSize(1);
        assertThat(methodResult.hasViolation()).isTrue();
        assertThat(methodResult.getFailureReport().getDetails()).hasSize(2);
        assertThat(constructorResult.hasViolation()).isTrue();
        assertThat(constructorResult.getFailureReport().getDetails()).hasSize(1);

        JavaClasses localAccumulatorClasses =
                new ClassFileImporter().importClasses(SyntheticLocalAccumulatorHolder.class);
        assertThat(
                        fields().should(notHaveMutableCollectionType())
                                .evaluate(localAccumulatorClasses)
                                .hasViolation())
                .isFalse();
        assertThat(
                        methods()
                                .should(notExposeMutableCollectionTypes())
                                .evaluate(localAccumulatorClasses)
                                .hasViolation())
                .isFalse();
        assertThat(
                        constructors()
                                .should(notAcceptMutableCollectionTypes())
                                .evaluate(localAccumulatorClasses)
                                .hasViolation())
                .isFalse();
    }

    @Test
    void productionCodeNeverBlocksSpawnsRawThreadsOrReadsTheSystemClock() {
        noClasses()
                .should()
                .callCodeUnitWhere(BLOCKING_THREADING_OR_SYSTEM_CLOCK)
                .check(PRODUCTION_CLASSES);
    }

    @Test
    void blockingRuleRejectsSleepWaitRawThreadsExecutorsAndClocklessNow() {
        JavaClasses syntheticClasses =
                new ClassFileImporter().importClasses(SyntheticBlockingHolder.class);
        var result =
                noClasses()
                        .should()
                        .callCodeUnitWhere(BLOCKING_THREADING_OR_SYSTEM_CLOCK)
                        .evaluate(syntheticClasses);

        assertThat(result.getFailureReport().getDetails()).hasSize(EXPECTED_BLOCKING_VIOLATIONS);
    }

    @Test
    void testsAvoidMockitoInFavorOfInMemoryFakes() {
        noClasses()
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage(MOCKITO_PACKAGE)
                .check(TEST_CLASSES);
    }

    @Test
    void testsNeverSleepInsteadOfAwaitingWithAwaitility() {
        noClasses()
                .that(EXCLUDING_RULE_FIXTURES)
                .should()
                .callCodeUnitWhere(SLEEP_CALL)
                .check(TEST_CLASSES);
    }

    @Test
    void sleepRuleRejectsThreadAndTimeUnitSleep() {
        JavaClasses syntheticClasses =
                new ClassFileImporter().importClasses(SyntheticBlockingHolder.class);
        var result = noClasses().should().callCodeUnitWhere(SLEEP_CALL).evaluate(syntheticClasses);

        assertThat(result.getFailureReport().getDetails()).hasSize(EXPECTED_SLEEP_VIOLATIONS);
    }

    private static ArchCondition<JavaField> notHaveMutableCollectionType() {
        return new ArchCondition<>("not have a mutable collection type") {
            @Override
            public void check(JavaField field, ConditionEvents events) {
                checkMutableCollectionTypes(
                        field, field.getFullName(), "uses", field.getType(), events);
            }
        };
    }

    private static ArchCondition<JavaMethod> notExposeMutableCollectionTypes() {
        return new ArchCondition<>("not expose mutable collection types in parameters or return") {
            @Override
            public void check(JavaMethod method, ConditionEvents events) {
                checkMutableCollectionTypes(
                        method, method.getFullName(), "returns", method.getReturnType(), events);
                for (JavaType paramType : method.getParameterTypes()) {
                    checkMutableCollectionTypes(
                            method, method.getFullName(), "accepts", paramType, events);
                }
            }
        };
    }

    private static ArchCondition<JavaConstructor> notAcceptMutableCollectionTypes() {
        return new ArchCondition<>("not accept mutable collection types in constructor") {
            @Override
            public void check(JavaConstructor constructor, ConditionEvents events) {
                for (JavaType paramType : constructor.getParameterTypes()) {
                    checkMutableCollectionTypes(
                            constructor, constructor.getFullName(), "accepts", paramType, events);
                }
            }
        };
    }

    private static void checkMutableCollectionTypes(
            Object owner,
            String ownerFullName,
            String relation,
            JavaType type,
            ConditionEvents events) {
        for (JavaClass involved : type.getAllInvolvedRawTypes()) {
            if (MUTABLE_COLLECTION_TYPE_NAMES.contains(involved.getName())) {
                events.add(
                        SimpleConditionEvent.violated(
                                owner,
                                ownerFullName
                                        + " "
                                        + relation
                                        + " mutable collection type "
                                        + involved.getName()));
            }
        }
    }

    private static List<String> packagesMissingAnnotation(
            JavaClasses classes, Class<? extends Annotation> annotation) {
        return classes.stream()
                .filter(cls -> !cls.getSimpleName().equals(PACKAGE_INFO_SIMPLE_NAME))
                .map(JavaClass::getPackageName)
                .distinct()
                .sorted()
                .filter(pkg -> !packageInfoAnnotatedWith(classes, pkg, annotation))
                .toList();
    }

    private static List<String> topLevelModulesMissingAnnotation(JavaClasses classes) {
        return classes.stream()
                .map(JavaClass::getPackageName)
                .filter(pkg -> pkg.startsWith(BASE_PACKAGE_PREFIX))
                .map(ArchitectureTestSupport::topLevelModulePackage)
                .distinct()
                .sorted()
                .filter(pkg -> !packageInfoAnnotatedWith(classes, pkg, ApplicationModule.class))
                .toList();
    }

    private static boolean packageInfoAnnotatedWith(
            JavaClasses classes, String packageName, Class<? extends Annotation> annotation) {
        String packageInfoClass = packageName + "." + PACKAGE_INFO_SIMPLE_NAME;
        return classes.contain(packageInfoClass)
                && classes.get(packageInfoClass).isAnnotatedWith(annotation);
    }

    private static boolean isBlockingThreadingOrSystemClock(CodeUnitCallTarget target) {
        String name = target.getName();
        JavaClass owner = target.getOwner();
        if (owner.getPackageName().equals(JAVA_TIME_PACKAGE) && name.equals("now")) {
            return !isSingleClockParameter(target.getRawParameterTypes());
        }
        return switch (owner.getName()) {
            case "java.lang.Thread" -> FORBIDDEN_THREAD_MEMBERS.contains(name);
            case "java.util.concurrent.TimeUnit" -> name.equals("sleep");
            case "java.util.concurrent.Executors" -> true;
            default -> name.equals("wait") && target.getRawParameterTypes().size() <= 2;
        };
    }

    private static boolean isSingleClockParameter(List<JavaClass> parameterTypes) {
        return parameterTypes.size() == 1
                && parameterTypes.getFirst().getName().equals(Clock.class.getName());
    }

    static class SyntheticUnannotated {}

    static class SyntheticBlockingHolder {

        private volatile boolean ready;

        void sleeps() throws InterruptedException {
            Thread.sleep(1L);
            Thread.sleep(Duration.ofMillis(1L));
            TimeUnit.MILLISECONDS.sleep(1L);
        }

        synchronized void waits() throws InterruptedException {
            while (!ready) {
                wait(1L);
            }
        }

        Thread rawThread() {
            return new Thread(() -> {});
        }

        Thread startedVirtualThread() {
            return Thread.startVirtualThread(() -> {});
        }

        Thread.Builder virtualBuilder() {
            return Thread.ofVirtual();
        }

        Thread.Builder platformBuilder() {
            return Thread.ofPlatform();
        }

        ExecutorService executor() {
            return Executors.newVirtualThreadPerTaskExecutor();
        }

        @SuppressWarnings("JavaTimeDefaultTimeZone")
        List<Object> clocklessNow() {
            return List.of(
                    Instant.now(),
                    LocalDate.now(),
                    LocalDate.now(ZoneId.of("UTC")),
                    LocalDateTime.now());
        }

        List<Object> allowedClockAwareCalls(Clock clock) {
            return List.of(Instant.now(clock), LocalDate.now(clock), Thread.currentThread());
        }
    }

    @SuppressWarnings("NonApiType")
    static class SyntheticMutableHolder {

        private final ArrayList<String> mutableField;

        SyntheticMutableHolder(ArrayList<String> items) {
            this.mutableField = items;
        }

        int fieldSize() {
            return mutableField.size();
        }

        HashSet<String> mutableSet() {
            return new HashSet<>();
        }

        int acceptMutableMap(HashMap<String, String> map) {
            return map.size();
        }
    }

    static class SyntheticLocalAccumulatorHolder {

        private final List<String> immutableField = List.of("seed");

        List<String> items() {
            return accumulate();
        }

        private List<String> accumulate() {
            List<String> items = new ArrayList<>(immutableField);
            Map<String, String> seen = new HashMap<>();
            seen.put("ok", "1");
            if (seen.containsKey("ok")) {
                items.add("ok");
            }
            return List.copyOf(items);
        }
    }
}
