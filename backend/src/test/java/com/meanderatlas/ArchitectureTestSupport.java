package com.meanderatlas;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;

final class ArchitectureTestSupport {

    static final String BASE_PACKAGE = "com.meanderatlas";
    static final String BASE_PACKAGE_PREFIX = BASE_PACKAGE + ".";

    static final JavaClasses PRODUCTION_CLASSES =
            new ClassFileImporter()
                    .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                    .importPackages(BASE_PACKAGE);

    static final JavaClasses TEST_CLASSES =
            new ClassFileImporter()
                    .withImportOption(ImportOption.Predefined.ONLY_INCLUDE_TESTS)
                    .importPackages(BASE_PACKAGE);

    private ArchitectureTestSupport() {}

    static String topLevelModulePackage(String packageName) {
        String remainder = packageName.substring(BASE_PACKAGE_PREFIX.length());
        int dot = remainder.indexOf('.');
        String moduleName = dot < 0 ? remainder : remainder.substring(0, dot);
        return BASE_PACKAGE_PREFIX + moduleName;
    }

    static boolean isProjectClass(String packageName) {
        return packageName.equals(BASE_PACKAGE) || packageName.startsWith(BASE_PACKAGE_PREFIX);
    }
}
