package com.fiapx.videoworker.architecture;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

@AnalyzeClasses(
        packages = "com.fiapx.videoworker",
        importOptions = ImportOption.DoNotIncludeTests.class
)
class CleanArchitectureTest {

    @ArchTest
    static final ArchRule domainShouldNotDependOnOuterLayersOrFrameworks = noClasses()
            .that().resideInAPackage("..domain..")
            .should().dependOnClassesThat()
            .resideInAnyPackage(
                    "..application..",
                    "..interfaces..",
                    "..infrastructure..",
                    "org.springframework..",
                    "software.amazon.awssdk..",
                    "com.fasterxml.jackson..",
                    "io.micrometer.."
            );

    @ArchTest
    static final ArchRule applicationShouldNotDependOnInterfacesOrInfrastructureOrFrameworks = noClasses()
            .that().resideInAPackage("..application..")
            .should().dependOnClassesThat()
            .resideInAnyPackage(
                    "..interfaces..",
                    "..infrastructure..",
                    "org.springframework..",
                    "software.amazon.awssdk..",
                    "com.fasterxml.jackson..",
                    "io.micrometer.."
            );

    @ArchTest
    static final ArchRule interfacesShouldNotDependOnInfrastructure = noClasses()
            .that().resideInAPackage("..interfaces..")
            .should().dependOnClassesThat()
            .resideInAPackage("..infrastructure..");
}
