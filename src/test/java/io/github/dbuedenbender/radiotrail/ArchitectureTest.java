package io.github.dbuedenbender.radiotrail;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/** Keeps the domain, services and native layer independent of JavaFX and the UI layer. */
@AnalyzeClasses(packages = "io.github.dbuedenbender.radiotrail", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    @ArchTest
    static final ArchRule nonUiCodeDoesNotDependOnUiOrJavaFx = noClasses()
            .that().resideOutsideOfPackage("..ui..").and().doNotHaveSimpleName("App")
            .should().dependOnClassesThat().resideInAnyPackage("..ui..", "javafx..");

    @ArchTest
    static final ArchRule uiDoesNotDependOnWinRtDirectly = noClasses()
            .that().resideInAPackage("..ui..")
            .should().dependOnClassesThat().resideInAPackage("..winrt..");

    @ArchTest
    static final ArchRule nativeLayerDoesNotDependOnUi = noClasses()
            .that().resideInAPackage("..winrt..")
            .should().dependOnClassesThat().resideInAnyPackage("..ui..", "..service..", "..admin..");
}
