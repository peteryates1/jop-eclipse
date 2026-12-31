# JOP in Eclipse

Projects for [JOP](https://github.com/peteryates1/jop-spinalhdl), the Java processor: pick a
design, write a program, and run or debug it in a simulator, on the design itself simulated, or
on the board. All of it is done by the `jop` command of a jop-spinalhdl repository, which works
without Eclipse as well; the plugin needs to know where that repository is, and `jop` needs a
JDK, sbt and, for the simulated design, Verilator.

- **File > New > Project > JOP > JOP Project** asks for a name and one of the repository's presets;
  it can clone a repository for that project alone, yours or a fork: **Window > Preferences > JOP** has the
  address it offers.
  The project is a Java project with a `jop.toml`
  ([what can be in it](https://github.com/peteryates1/jop-spinalhdl/blob/main/docs/programmers-guide.md)),
  a program to begin with, and JOP's library in place of the JRE's: the editor marks what JOP has not.
- **Building** it makes the design's library and simulators, in most of a minute the first time and
  again only when `jop.toml` or the repository has changed. A mistake in `jop.toml` is a problem at
  its line. The project's **Properties > JOP** changes the preset, the program and the ports (from those connected), and has a
  table of settings, the devices among them: what each is, what it can be in this design, and the way back.
- **A design of its own:** a button there copies the preset's file into the project as `design.toml`,
  for clocks, cores, caches, compute units and devices of one's own.
- **Run As** and **Debug As > JOP Program** run it *in the simulator* (quick), *on the simulated
  design* (exact, and slower) or *on the board* (which has to hold the design). Debugging is
  Eclipse's own for Java: breakpoints, steps, variables. In **Run Configurations** the simulated
  design's console can be a serial port, `/tmp/jop` for instance, for PuTTY or any other terminal;
  the program begins when the terminal has opened it.
- **Debug As > JOP Microcode, from Reset** is JOP's own microcode on the simulated design: the boot
  code, and what each bytecode does. Breakpoints, steps of a microinstruction (F5, F6) or to the next
  bytecode (F7), the registers, the stack and the microcode's variables. The sources are in the
  project's folder `microcode`, a link to the repository's: a change there is in the next build.
- **Run > Step into Microcode**, from a Java breakpoint on the simulated design, goes into the microcode of the
  next bytecode, and **Back to Java** to the bytecode after it. Both are in the Debug view too.
- **Microcode** (`.asm`, `.mic`, `.inc`) has an editor with highlighting, completion, help and an outline,
  and a small simulator of its own (**Debug As > JOP Microcode Debug**) for files without `#include`
  and without the compute units.

## Icons

`icons/make-icons.py` makes them from Eclipse's own symbols, in `icons/eclipse`, and a circuit board.
Those symbols, and so the icons with one, are under the Eclipse Public License 2.0
([which they are](icons/eclipse/NOTICE)); everything else here is under the GPL, version 3 or later.

## Building

The [guide](https://github.com/peteryates1/jop-spinalhdl/blob/main/docs/getting-started-eclipse.md)
has it step by step. With Java 21 and Maven 3.9 (`-DskipTests` makes it without them):

    JOP_REPOSITORY=<jop-spinalhdl> xvfb-run -a mvn clean verify

`JopProjectTest` does what is above in Eclipse's windows, with that repository's `jop`. The update
site is then in `com.jopdesign.site/target/repository`: **Help > Install New Software**.

| Bundle | |
|---|---|
| `com.jopdesign.core` | the `jop` command, `jop.toml`, a project's nature, builder and library; the microcode's parser and simulator |
| `com.jopdesign.ui` | the wizard, the pages, the launches |
| `com.jopdesign.microcode` | the microcode's editor and debugger |
| `com.jopdesign.tests` | the tests |
