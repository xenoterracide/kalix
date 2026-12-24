// SPDX-FileCopyrightText: 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.engine.it;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Materializes the Canonical, Sibling, and Nested Sample Projects the build integration tests use.
 */
public final class SampleProjects {

  /** The Nested Sample Project's pom with its subproject declared the explicit Maven way. */
  public static final String DECLARED_POM = """
  <?xml version="1.0" encoding="UTF-8"?>
  <project xmlns="http://maven.apache.org/POM/4.0.0">
    <modelVersion>4.0.0</modelVersion>
    <groupId>com.example</groupId>
    <artifactId>nested-parent</artifactId>
    <version>1.0.0</version>
    <packaging>pom</packaging>
    <modules>
      <module>modules/com.example.nested</module>
    </modules>
  </project>
  """;

  private static final String BOM_POM = """
  <?xml version="1.0" encoding="UTF-8"?>
  <project xmlns="http://maven.apache.org/POM/4.0.0">
    <modelVersion>4.0.0</modelVersion>
    <groupId>com.example</groupId>
    <artifactId>app-parent</artifactId>
    <version>1.0.0</version>
    <packaging>pom</packaging>
    <dependencyManagement>
      <dependencies>
        <dependency>
          <groupId>org.apache.commons</groupId>
          <artifactId>commons-lang3</artifactId>
          <version>3.18.0</version>
        </dependency>
      </dependencies>
    </dependencyManagement>
  </project>
  """;

  private static final String MINIMAL_POM = """
  <?xml version="1.0" encoding="UTF-8"?>
  <project xmlns="http://maven.apache.org/POM/4.0.0">
    <modelVersion>4.0.0</modelVersion>
    <groupId>com.example</groupId>
    <artifactId>nested-parent</artifactId>
    <version>1.0.0</version>
    <packaging>pom</packaging>
  </project>
  """;

  private static final String NESTED_MODULE_INFO = """
  module com.example.nested {
  }
  """;

  private static final String MODULE_INFO = """
  module com.example.app {
    requires org.apache.commons.lang3;
  }
  """;

  private static final String GREETER = """
  package com.example.app;

  class Greeter {
    String greet() {
      return "hello";
    }
  }
  """;

  private static final String DEP_MODULE_INFO = """
  module com.example.dep {
    requires com.example.provider;
  }
  """;

  private static final String PROVIDER_MODULE_INFO = """
  module com.example.provider {
    exports com.example.provider;
  }
  """;

  private static final String PROVIDER_TEXT = """
  package com.example.provider;

  public class Text {
    public static String message() {
      return "hello from the provider";
    }
  }
  """;

  private static final String DEP_GREETER = """
  package com.example.dep;

  import com.example.provider.Text;

  class Greeter {
    String greet() {
      return Text.message();
    }
  }
  """;

  private SampleProjects() {}

  /**
   * Writes the Canonical Sample Project's files, without a {@code kalyx.lock}.
   *
   * @param dir the directory the project is written into
   * @return the project root, {@code dir} itself
   * @throws IOException when the files cannot be written
   */
  public static Path writeTo(Path dir) throws IOException {
    var root = dir.toAbsolutePath().normalize();
    Files.createDirectories(root.resolve(".config/klx"));
    Files.writeString(root.resolve(".config/klx/pom.xml"), BOM_POM);
    Files.createDirectories(root.resolve("com.example.app/src/main/java/com/example/app"));
    Files.writeString(root.resolve("com.example.app/src/main/java/module-info.java"), MODULE_INFO);
    Files.writeString(root.resolve("com.example.app/src/main/java/com/example/app/Greeter.java"), GREETER);
    return root;
  }

  /**
   * Writes the Sibling Sample Project's files, without a {@code kalyx.lock}: a dependent whose
   * directory sorts before its provider's, so an alphabetical compile order cannot build it.
   *
   * @param dir the directory the project is written into
   * @return the project root, {@code dir} itself
   * @throws IOException when the files cannot be written
   */
  public static Path writeSiblingsTo(Path dir) throws IOException {
    var root = dir.toAbsolutePath().normalize();
    Files.createDirectories(root.resolve(".config/klx"));
    Files.writeString(root.resolve(".config/klx/pom.xml"), BOM_POM);
    Files.createDirectories(root.resolve("com.example.dep/src/main/java/com/example/dep"));
    Files.writeString(root.resolve("com.example.dep/src/main/java/module-info.java"), DEP_MODULE_INFO);
    Files.writeString(root.resolve("com.example.dep/src/main/java/com/example/dep/Greeter.java"), DEP_GREETER);
    Files.createDirectories(root.resolve("com.example.provider/src/main/java/com/example/provider"));
    Files.writeString(root.resolve("com.example.provider/src/main/java/module-info.java"), PROVIDER_MODULE_INFO);
    Files.writeString(root.resolve("com.example.provider/src/main/java/com/example/provider/Text.java"), PROVIDER_TEXT);
    return root;
  }

  /**
   * Writes the Nested Sample Project's files, without a {@code kalyx.lock}: one subproject inside
   * a container directory, its pom declaring nothing.
   *
   * @param dir the directory the project is written into
   * @return the project root, {@code dir} itself
   * @throws IOException when the files cannot be written
   */
  public static Path writeNestedTo(Path dir) throws IOException {
    return writeNestedTo(dir, MINIMAL_POM);
  }

  /**
   * Writes the Nested Sample Project's files with the given pom, without a {@code kalyx.lock}.
   *
   * @param dir the directory the project is written into
   * @param pom the project's BOM pom content
   * @return the project root, {@code dir} itself
   * @throws IOException when the files cannot be written
   */
  public static Path writeNestedTo(Path dir, String pom) throws IOException {
    var root = dir.toAbsolutePath().normalize();
    Files.createDirectories(root.resolve(".config/klx"));
    Files.writeString(root.resolve(".config/klx/pom.xml"), pom);
    var source = root.resolve("modules/com.example.nested/src/main/java");
    Files.createDirectories(source);
    Files.writeString(source.resolve("module-info.java"), NESTED_MODULE_INFO);
    return root;
  }
}
