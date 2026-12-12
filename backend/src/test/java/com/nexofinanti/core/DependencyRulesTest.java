package com.nexofinanti.core;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.Test;

class DependencyRulesTest {
  @Test
  void domainDoesNotDependOnFrameworkOrAdapters() {
    JavaClasses classes = new ClassFileImporter().importPackages("com.nexofinanti.core");
    ArchRule rule =
        noClasses()
            .that()
            .resideInAPackage("..domain..")
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage("org.springframework..", "..infrastructure..", "..presentation..");

    rule.check(classes);
  }
}
