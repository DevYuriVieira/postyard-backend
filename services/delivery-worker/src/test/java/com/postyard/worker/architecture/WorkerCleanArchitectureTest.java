package com.postyard.worker.architecture;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

class WorkerCleanArchitectureTest {

    private static final JavaClasses CLASSES = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.postyard.worker");

    @Test
    void domainShouldNotDependOnFrameworksOrOuterLayers() {
        noClasses()
                .that().resideInAPackage("..domain..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        "org.springframework..",
                        "jakarta.mail..",
                        "tools.jackson..",
                        "com.fasterxml.jackson..",
                        "..application..",
                        "..infrastructure.."
                )
                .check(CLASSES);
    }

    @Test
    void applicationShouldNotDependOnFrameworksOrInfrastructure() {
        noClasses()
                .that().resideInAPackage("..application..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        "org.springframework..",
                        "jakarta.mail..",
                        "tools.jackson..",
                        "com.fasterxml.jackson..",
                        "..infrastructure.."
                )
                .check(CLASSES);
    }

    @Test
    void workerMustNotDependOnDatabaseOrWebFrameworks() {
        noClasses()
                .that().resideInAPackage("com.postyard.worker..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        "jakarta.persistence..",
                        "org.hibernate..",
                        "javax.sql..",
                        "java.sql..",
                        "org.postgresql..",
                        "org.springframework.web..",
                        "org.springframework.data.jpa.."
                )
                .check(CLASSES);
    }
}
