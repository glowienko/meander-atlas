package com.meanderatlas;

import static com.meanderatlas.ArchitectureTestSupport.BASE_PACKAGE_PREFIX;
import static com.meanderatlas.ArchitectureTestSupport.PRODUCTION_CLASSES;
import static com.meanderatlas.ArchitectureTestSupport.topLevelModulePackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;

import com.meanderatlas.atlas.AtlasFacade;
import com.meanderatlas.atlas.domain.AtlasHealthRepository;
import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.JavaType;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;
import org.springframework.modulith.docs.Documenter;

class ModuleBoundariesArchitectureTest {

    private static final String DOCS_MODULES_RELATIVE_PATH = "../docs/modules";
    private static final String MODULE_DOC_PREFIX = "module-";
    private static final String MODULE_DOC_SUFFIX = ".adoc";
    private static final String SYNC_MODULE_DOCS_PROPERTY = "meanderatlas.syncModuleDocs";
    private static final String DEFAULT_SYNC_MODULE_DOCS = "true";
    private static final String DOMAIN_PACKAGE_PATTERN = "..domain..";
    private static final String APPLICATION_PACKAGE_PATTERN = "..application..";
    private static final String ADAPTER_PACKAGE_PATTERN = "..adapter..";
    private static final String FACADE_SUFFIX = "Facade";
    private static final String REPOSITORY_SUFFIX = "Repository";
    private static final int MAX_REPOSITORY_METHODS = 15;
    private static final int EXPECTED_SYNTHETIC_VIOLATIONS = 2;
    private static final String[] FORBIDDEN_DOMAIN_PACKAGES = {
        "org.springframework..", "java.sql.."
    };
    private static final Set<String> INTERNAL_SUBPACKAGES =
            Set.of("domain", "application", "adapter");

    @Test
    void verifiesApplicationModulesAndRegeneratesModuleDocs() throws IOException {
        ApplicationModules modules = ApplicationModules.of(MeanderAtlasApplication.class);
        modules.verify();

        if (!Boolean.parseBoolean(
                System.getProperty(SYNC_MODULE_DOCS_PROPERTY, DEFAULT_SYNC_MODULE_DOCS))) {
            return;
        }

        Path docsDir = Path.of(DOCS_MODULES_RELATIVE_PATH).toAbsolutePath().normalize();
        Files.createDirectories(docsDir);
        try (var existing = Files.list(docsDir)) {
            for (Path path : existing.toList()) {
                Path fileName = path.getFileName();
                if (fileName != null
                        && fileName.toString().startsWith(MODULE_DOC_PREFIX)
                        && fileName.toString().endsWith(MODULE_DOC_SUFFIX)) {
                    Files.deleteIfExists(path);
                }
            }
        }
        new Documenter(modules, Documenter.Options.defaults().withOutputFolder(docsDir.toString()))
                .writeModuleCanvases(Documenter.CanvasOptions.defaults());
    }

    @Test
    void domainPackagesRemainFreeOfSpringAndSqlDependencies() {
        noClasses()
                .that()
                .resideInAPackage(DOMAIN_PACKAGE_PATTERN)
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage(FORBIDDEN_DOMAIN_PACKAGES)
                .allowEmptyShould(false)
                .check(PRODUCTION_CLASSES);
    }

    @Test
    void facadePublicMethodsNeverExposeInternalModuleTypes() {
        methods()
                .that()
                .areDeclaredInClassesThat()
                .haveSimpleNameEndingWith(FACADE_SUFFIX)
                .and()
                .arePublic()
                .should(notExposeInternalModuleTypes())
                .allowEmptyShould(false)
                .check(PRODUCTION_CLASSES);
    }

    @Test
    void facadeRuleRejectsGenericInternalReturnAndParameterTypes() {
        JavaClasses syntheticClasses =
                new ClassFileImporter().importClasses(SyntheticLeakyFacade.class);
        var result =
                methods()
                        .that()
                        .areDeclaredInClassesThat()
                        .haveSimpleNameEndingWith(FACADE_SUFFIX)
                        .and()
                        .arePublic()
                        .should(notExposeInternalModuleTypes())
                        .evaluate(syntheticClasses);

        assertThat(result.hasViolation()).isTrue();
        assertThat(result.getFailureReport().getDetails()).hasSize(EXPECTED_SYNTHETIC_VIOLATIONS);
    }

    @Test
    void applicationLayerNeverDependsOnAdapters() {
        noClasses()
                .that()
                .resideInAPackage(APPLICATION_PACKAGE_PATTERN)
                .should()
                .dependOnClassesThat()
                .resideInAPackage(ADAPTER_PACKAGE_PATTERN)
                .check(PRODUCTION_CLASSES);
    }

    @Test
    void internalModuleClassesNeverDependOnOwnModuleFacade() {
        classes()
                .that()
                .resideInAnyPackage(
                        ADAPTER_PACKAGE_PATTERN,
                        APPLICATION_PACKAGE_PATTERN,
                        DOMAIN_PACKAGE_PATTERN)
                .should(notDependOnOwnModuleFacade())
                .allowEmptyShould(false)
                .check(PRODUCTION_CLASSES);
    }

    @Test
    void ownModuleFacadeRuleRejectsSameModuleInternalDependencyAndAllowsCrossModule() {
        JavaClass atlasFacade = PRODUCTION_CLASSES.get(AtlasFacade.class);
        assertThat(isOwnModuleFacadeDependency("com.meanderatlas.atlas.adapter.web", atlasFacade))
                .isTrue();
        assertThat(
                        isOwnModuleFacadeDependency(
                                "com.meanderatlas.atlas.adapter.persistence", atlasFacade))
                .isTrue();
        assertThat(isOwnModuleFacadeDependency("com.meanderatlas.atlas.application", atlasFacade))
                .isTrue();
        assertThat(
                        isOwnModuleFacadeDependency(
                                "com.meanderatlas.ingestion.adapter.web", atlasFacade))
                .isFalse();
        assertThat(
                        isOwnModuleFacadeDependency(
                                "com.meanderatlas.ingestion.application", atlasFacade))
                .isFalse();
    }

    @Test
    void facadesAreOnlyCreatedWhenCalledByAnotherModule() {
        classes()
                .that()
                .haveSimpleNameEndingWith(FACADE_SUFFIX)
                .should(haveCrossModuleCaller())
                .allowEmptyShould(false)
                .check(PRODUCTION_CLASSES);
    }

    @Test
    void crossModuleFacadeRuleRejectsFacadeWithoutExternalModuleCaller() {
        JavaClasses syntheticClasses =
                new ClassFileImporter().importClasses(SyntheticLeakyFacade.class);
        var result =
                classes()
                        .that()
                        .haveSimpleNameEndingWith(FACADE_SUFFIX)
                        .should(haveCrossModuleCaller())
                        .evaluate(syntheticClasses);

        assertThat(result.hasViolation()).isTrue();
        assertThat(result.getFailureReport().getDetails()).hasSize(1);
    }

    @Test
    void repositoryInterfacesStayFocused() {
        classes()
                .that()
                .areInterfaces()
                .and()
                .haveSimpleNameEndingWith(REPOSITORY_SUFFIX)
                .should(haveAtMostDeclaredMethods(MAX_REPOSITORY_METHODS))
                .allowEmptyShould(false)
                .check(PRODUCTION_CLASSES);
    }

    @Test
    void repositoryMethodLimitRuleRejectsOversizedRepositoryInterface() {
        JavaClasses syntheticClasses =
                new ClassFileImporter().importClasses(SyntheticOversizedRepository.class);
        var result =
                classes()
                        .that()
                        .areInterfaces()
                        .and()
                        .haveSimpleNameEndingWith(REPOSITORY_SUFFIX)
                        .should(haveAtMostDeclaredMethods(1))
                        .evaluate(syntheticClasses);

        assertThat(result.hasViolation()).isTrue();
        assertThat(result.getFailureReport().getDetails()).hasSize(1);
    }

    private static ArchCondition<JavaClass> notDependOnOwnModuleFacade() {
        return new ArchCondition<>("not depend on its own module's *Facade") {
            @Override
            public void check(JavaClass adapterClass, ConditionEvents events) {
                for (Dependency dependency : adapterClass.getDirectDependenciesFromSelf()) {
                    JavaClass target = dependency.getTargetClass();
                    if (isOwnModuleFacadeDependency(adapterClass.getPackageName(), target)) {
                        events.add(
                                SimpleConditionEvent.violated(
                                        adapterClass,
                                        adapterClass.getName()
                                                + " depends on own-module facade "
                                                + target.getName()
                                                + "; invoke application use cases directly"));
                    }
                }
            }
        };
    }

    private static ArchCondition<JavaClass> haveCrossModuleCaller() {
        return new ArchCondition<>("be called by at least one other module") {
            @Override
            public void check(JavaClass facadeClass, ConditionEvents events) {
                String facadeModule = facadeClass.getPackageName();
                boolean hasExternalCaller =
                        facadeClass.getDirectDependenciesToSelf().stream()
                                .map(Dependency::getOriginClass)
                                .map(JavaClass::getPackageName)
                                .filter(pkg -> pkg.startsWith(BASE_PACKAGE_PREFIX))
                                .map(ArchitectureTestSupport::topLevelModulePackage)
                                .anyMatch(callerModule -> !callerModule.equals(facadeModule));
                if (!hasExternalCaller) {
                    events.add(
                            SimpleConditionEvent.violated(
                                    facadeClass,
                                    facadeClass.getName()
                                            + " has no cross-module callers; invoke application"
                                            + " use cases directly instead of adding a facade"));
                }
            }
        };
    }

    private static ArchCondition<JavaClass> haveAtMostDeclaredMethods(int maxMethods) {
        return new ArchCondition<>("declare at most " + maxMethods + " methods") {
            @Override
            public void check(JavaClass repository, ConditionEvents events) {
                int count = repository.getMethods().size();
                if (count > maxMethods) {
                    events.add(
                            SimpleConditionEvent.violated(
                                    repository,
                                    repository.getName()
                                            + " declares "
                                            + count
                                            + " methods (max "
                                            + maxMethods
                                            + "); split into focused repositories"));
                }
            }
        };
    }

    private static boolean isOwnModuleFacadeDependency(String sourcePackage, JavaClass target) {
        if (!sourcePackage.startsWith(BASE_PACKAGE_PREFIX)
                || !target.getSimpleName().endsWith(FACADE_SUFFIX)) {
            return false;
        }
        return target.getPackageName().equals(topLevelModulePackage(sourcePackage));
    }

    private static ArchCondition<JavaMethod> notExposeInternalModuleTypes() {
        return new ArchCondition<>(
                "not expose internal module types in parameters or return type") {
            @Override
            public void check(JavaMethod method, ConditionEvents events) {
                for (JavaClass returnType : method.getReturnType().getAllInvolvedRawTypes()) {
                    if (isInternalModuleType(returnType)) {
                        events.add(
                                SimpleConditionEvent.violated(
                                        method,
                                        method.getFullName()
                                                + " returns internal type "
                                                + returnType.getName()));
                    }
                }
                for (JavaType parameterType : method.getParameterTypes()) {
                    for (JavaClass involved : parameterType.getAllInvolvedRawTypes()) {
                        if (isInternalModuleType(involved)) {
                            events.add(
                                    SimpleConditionEvent.violated(
                                            method,
                                            method.getFullName()
                                                    + " accepts internal type "
                                                    + involved.getName()));
                        }
                    }
                }
            }
        };
    }

    private static boolean isInternalModuleType(JavaClass type) {
        String pkg = type.getPackageName();
        if (!pkg.startsWith(BASE_PACKAGE_PREFIX)) {
            return false;
        }
        for (String segment : INTERNAL_SUBPACKAGES) {
            if (pkg.endsWith("." + segment) || pkg.contains("." + segment + ".")) {
                return true;
            }
        }
        return false;
    }

    static class SyntheticLeakyFacade {

        public List<AtlasHealthRepository> leakyReturn() {
            return List.of();
        }

        public void leakyParam(List<AtlasHealthRepository> repositories) {}
    }

    interface SyntheticOversizedRepository {
        void first();

        void second();
    }
}
