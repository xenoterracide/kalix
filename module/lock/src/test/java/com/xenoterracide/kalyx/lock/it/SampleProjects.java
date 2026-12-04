// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.lock.it;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Materializes the Canonical and Sibling Sample Projects the integration tests lock, build, and
 * test.
 */
public final class SampleProjects {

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
        <dependency>
          <groupId>org.junit.jupiter</groupId>
          <artifactId>junit-jupiter</artifactId>
          <version>6.1.3</version>
        </dependency>
        <dependency>
          <groupId>org.junit.platform</groupId>
          <artifactId>junit-platform-console</artifactId>
          <version>6.1.3</version>
        </dependency>
      </dependencies>
    </dependencyManagement>
  </project>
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

  private static final String WHITEBOX_TEST = """
  package com.example.app;

  import org.junit.jupiter.api.Test;
  import static org.junit.jupiter.api.Assertions.assertEquals;

  class GreeterWhiteboxTest {
    @Test
    void readsPackagePrivate() {
      assertEquals("hello", new Greeter().greet());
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

  private static final String DEP_WHITEBOX_TEST = """
  package com.example.dep;

  import org.junit.jupiter.api.Test;
  import static org.junit.jupiter.api.Assertions.assertEquals;

  class GreeterWhiteboxTest {
    @Test
    void readsPackagePrivateAcrossTheSibling() {
      assertEquals("hello from the provider", new Greeter().greet());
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
    Files.createDirectories(root.resolve("src/com.example.app/main/java/com/example/app"));
    Files.writeString(root.resolve("src/com.example.app/main/java/module-info.java"), MODULE_INFO);
    Files.writeString(root.resolve("src/com.example.app/main/java/com/example/app/Greeter.java"), GREETER);
    Files.createDirectories(root.resolve("src/com.example.app/test/java/com/example/app"));
    Files.writeString(
      root.resolve("src/com.example.app/test/java/com/example/app/GreeterWhiteboxTest.java"),
      WHITEBOX_TEST
    );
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
    Files.createDirectories(root.resolve("src/com.example.dep/main/java/com/example/dep"));
    Files.writeString(root.resolve("src/com.example.dep/main/java/module-info.java"), DEP_MODULE_INFO);
    Files.writeString(root.resolve("src/com.example.dep/main/java/com/example/dep/Greeter.java"), DEP_GREETER);
    Files.createDirectories(root.resolve("src/com.example.dep/test/java/com/example/dep"));
    Files.writeString(
      root.resolve("src/com.example.dep/test/java/com/example/dep/GreeterWhiteboxTest.java"),
      DEP_WHITEBOX_TEST
    );
    Files.createDirectories(root.resolve("src/com.example.provider/main/java/com/example/provider"));
    Files.writeString(root.resolve("src/com.example.provider/main/java/module-info.java"), PROVIDER_MODULE_INFO);
    Files.writeString(root.resolve("src/com.example.provider/main/java/com/example/provider/Text.java"), PROVIDER_TEXT);
    return root;
  }
}
