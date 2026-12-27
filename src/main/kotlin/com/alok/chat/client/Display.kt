package com.alok.chat.client

import org.jline.reader.LineReader
import org.jline.terminal.Terminal

interface Display {
  val rows: Int
  val cols: Int

  fun show(frame: List<String>)
}

class JLineDisplay(private val terminal: Terminal, private val reader: LineReader) : Display {
  private val ansi = System.getenv("TERM").let { !it.isNullOrBlank() && it != "dumb" }
  private var previous: Set<String> = emptySet()

  override val rows: Int
    get() = terminal.size.rows.takeIf { it > 0 } ?: 24

  override val cols: Int
    get() = terminal.size.columns.takeIf { it > 0 } ?: 80

  @Synchronized
  override fun show(frame: List<String>) {
    if (ansi) {
      terminal.writer().print("\u001b[2J\u001b[3J\u001b[H")
      terminal.writer().flush()
      reader.printAbove(frame.joinToString("\n"))
    } else {
      val fresh = frame.filter { it !in previous && !it.startsWith("─") }
      previous = frame.toSet()
      if (fresh.isNotEmpty()) reader.printAbove(fresh.joinToString("\n"))
    }
  }
}
