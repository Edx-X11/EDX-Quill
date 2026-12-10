// This program allows the user to add notes with an index and content.
// The user can add notes indefinitely until they choose to stop by typing 'exit'.
// The program then displays the added notes and exports them to a text file named 'notes.txt'.

use std::fs::File;
use std::io::{self, BufWriter, Write};

struct Note {
    index: u32,
    content: String,
}

struct NoteKeepingProgram {
    notes: Vec<Note>,
}

/// Prints a prompt and reads one line. Returns None at end of input (Ctrl+D) or on a read error.
fn prompt(text: &str) -> Option<String> {
    println!("{text}");
    let mut line = String::new();
    match io::stdin().read_line(&mut line) {
        Ok(0) | Err(_) => None,
        Ok(_) => Some(line.trim().to_string()),
    }
}

impl NoteKeepingProgram {
    fn new() -> NoteKeepingProgram {
        NoteKeepingProgram { notes: Vec::new() }
    }

    fn add_note(&mut self, index: u32, content: String) {
        self.notes.push(Note { index, content });
    }

    fn display_notes(&self) {
        if self.notes.is_empty() {
            println!("No notes added.");
        }
        for note in &self.notes {
            println!("{}: {}", note.index, note.content);
        }
    }

    fn export_notes_to_file(&self, filename: &str) -> io::Result<()> {
        let mut file = BufWriter::new(File::create(filename)?);
        for note in &self.notes {
            writeln!(file, "{}: {}", note.index, note.content)?;
        }
        file.flush()
    }

    fn add_note_from_input(&mut self) {
        loop {
            let Some(index_input) = prompt("Enter the index for the note (or type 'exit' to stop adding notes):") else {
                break;
            };
            if index_input.eq_ignore_ascii_case("exit") {
                break;
            }
            // A typo asks again instead of crashing the program
            let Ok(index) = index_input.parse::<u32>() else {
                println!("'{index_input}' isn't a valid number, try again.");
                continue;
            };

            let Some(content) = prompt("Enter the content for the note:") else {
                break;
            };
            self.add_note(index, content);
        }
    }
}

fn main() {
    let mut note_program = NoteKeepingProgram::new();

    note_program.add_note_from_input();

    note_program.display_notes();

    match note_program.export_notes_to_file("notes.txt") {
        Ok(()) => println!("Saved {} note(s) to notes.txt", note_program.notes.len()),
        Err(e) => eprintln!("Couldn't write notes.txt: {e}"),
    }
}
