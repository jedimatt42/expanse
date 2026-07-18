# Speech Vocabulary Built-in Enum

Expanse provides a predefined set of `VOCAB_*` enum constants matching the
TI-99/4A speech synthesizer's resident vocabulary ROM addresses. Use these
constants with the `speech_say_vocab()` FC API to make the speech synthesizer
speak words and phrases without loading custom LPC data.

## Usage

```c
void main() {
    speech_say_vocab(VOCAB_HELLO);
    speech_say_vocab(VOCAB_GOODBYE);
}
```

## Enum Constants

Values are the LPC data addresses in the speech synthesizer ROM
(`>1000`–`>7FFF` address range, referenced by `speech_say_vocab` and related
FC API calls).

| Constant                  | Value    | Phrase                      |
| ------------------------- | -------- | --------------------------- |
| `VOCAB_0`                 | `0x13C3` | "zero"                      |
| `VOCAB_1`                 | `0x1409` | "one"                       |
| `VOCAB_2`                 | `0x145C` | "two"                       |
| `VOCAB_3`                 | `0x149A` | "three"                     |
| `VOCAB_4`                 | `0x14E7` | "four"                      |
| `VOCAB_5`                 | `0x1531` | "five"                      |
| `VOCAB_6`                 | `0x15A8` | "six"                       |
| `VOCAB_7`                 | `0x15E8` | "seven"                     |
| `VOCAB_8`                 | `0x1637` | "eight"                     |
| `VOCAB_9`                 | `0x1664` | "nine"                      |
| `VOCAB_A_ay`              | `0x16E4` | "A" (long A)                |
| `VOCAB_A1_uh`             | `0x1700` | "A" (short A)               |
| `VOCAB_ABOUT`             | `0x1714` | "about"                     |
| `VOCAB_AFTER`             | `0x1769` | "after"                     |
| `VOCAB_AGAIN`             | `0x17A5` | "again"                     |
| `VOCAB_ALL`               | `0x1807` | "all"                       |
| `VOCAB_AM`                | `0x1830` | "am"                        |
| `VOCAB_AN`                | `0x1876` | "an"                        |
| `VOCAB_AND`               | `0x18AC` | "and"                       |
| `VOCAB_ANSWER`            | `0x1913` | "answer"                    |
| `VOCAB_ANY`               | `0x1962` | "any"                       |
| `VOCAB_ARE`               | `0x556E` | "are"                       |
| `VOCAB_AS`                | `0x19A7` | "as"                        |
| `VOCAB_ASSUME`            | `0x19E8` | "assume"                    |
| `VOCAB_AT`                | `0x1A25` | "at"                        |
| `VOCAB_B`                 | `0x1A42` | "B"                         |
| `VOCAB_BACK`              | `0x1A64` | "back"                      |
| `VOCAB_BASE`              | `0x1A8F` | "base"                      |
| `VOCAB_BE`                | `0x1A42` | "be" (alias for B)          |
| `VOCAB_BETWEEN`           | `0x1ADE` | "between"                   |
| `VOCAB_BLACK`             | `0x1B47` | "black"                     |
| `VOCAB_BLUE`              | `0x1B8A` | "blue"                      |
| `VOCAB_BOTH`              | `0x1BB6` | "both"                      |
| `VOCAB_BOTTOM`            | `0x1BEA` | "bottom"                    |
| `VOCAB_BUT`               | `0x1C20` | "but"                       |
| `VOCAB_BUY`               | `0x1C48` | "buy"                       |
| `VOCAB_BY`                | `0x1C48` | "by" (alias for BUY)        |
| `VOCAB_BYE`               | `0x1C48` | "bye" (alias for BUY)       |
| `VOCAB_C`                 | `0x1C86` | "C"                         |
| `VOCAB_CAN`               | `0x1CD9` | "can"                       |
| `VOCAB_CASSETTE`          | `0x1D10` | "cassette"                  |
| `VOCAB_CENTER`            | `0x1D47` | "center"                    |
| `VOCAB_CHECK`             | `0x1D82` | "check"                     |
| `VOCAB_CHOICE`            | `0x1DA2` | "choice"                    |
| `VOCAB_CLEAR`             | `0x1DE6` | "clear"                     |
| `VOCAB_COLOR`             | `0x1E20` | "color"                     |
| `VOCAB_COME`              | `0x1E54` | "come"                      |
| `VOCAB_COMES`             | `0x1E87` | "comes"                     |
| `VOCAB_COMMA`             | `0x1EDE` | "comma"                     |
| `VOCAB_COMMAND`           | `0x1F1A` | "command"                   |
| `VOCAB_COMPLETE`          | `0x1F71` | "complete"                  |
| `VOCAB_COMPLETED`         | `0x1FCD` | "completed"                 |
| `VOCAB_COMPUTER`          | `0x2034` | "computer"                  |
| `VOCAB_CONNECTED`         | `0x208B` | "connected"                 |
| `VOCAB_CONSOLE`           | `0x20F3` | "console"                   |
| `VOCAB_CORRECT`           | `0x213C` | "correct"                   |
| `VOCAB_COURSE`            | `0x2182` | "course"                    |
| `VOCAB_CYAN`              | `0x21C0` | "cyan"                      |
| `VOCAB_D`                 | `0x2203` | "D"                         |
| `VOCAB_DATA`              | `0x223C` | "data"                      |
| `VOCAB_DECIDE`            | `0x2294` | "decide"                    |
| `VOCAB_DEVICE`            | `0x22FD` | "device"                    |
| `VOCAB_DID`               | `0x2366` | "did"                       |
| `VOCAB_DIFFERENT`         | `0x23C4` | "different"                 |
| `VOCAB_DISKETTE`          | `0x242D` | "diskette"                  |
| `VOCAB_DO`                | `0x2480` | "do"                        |
| `VOCAB_DOES`              | `0x24B3` | "does"                      |
| `VOCAB_DOING`             | `0x24EA` | "doing"                     |
| `VOCAB_DONE`              | `0x253E` | "done"                      |
| `VOCAB_DOUBLE`            | `0x2599` | "double"                    |
| `VOCAB_DOWN`              | `0x25D3` | "down"                      |
| `VOCAB_DRAW`              | `0x2612` | "draw"                      |
| `VOCAB_DRAWING`           | `0x2668` | "drawing"                   |
| `VOCAB_E`                 | `0x26CB` | "E"                         |
| `VOCAB_EACH`              | `0x26F0` | "each"                      |
| `VOCAB_EIGHT`             | `0x1637` | "eight" (alias for 8)       |
| `VOCAB_EIGHTY`            | `0x2723` | "eighty"                    |
| `VOCAB_ELEVEN`            | `0x2579` | "eleven"                    |
| `VOCAB_ELSE`              | `0x27B6` | "else"                      |
| `VOCAB_END`               | `0x27F5` | "end"                       |
| `VOCAB_ENDS`              | `0x2866` | "ends"                      |
| `VOCAB_ENTER`             | `0x28AD` | "enter"                     |
| `VOCAB_ERROR`             | `0x28EF` | "error"                     |
| `VOCAB_EXACTLY`           | `0x2937` | "exactly"                   |
| `VOCAB_EYE`               | `0x3793` | "eye"                       |
| `VOCAB_F`                 | `0x299F` | "F"                         |
| `VOCAB_FIFTEEN`           | `0x29C2` | "fifteen"                   |
| `VOCAB_FIFTY`             | `0x2A1D` | "fifty"                     |
| `VOCAB_FIGURE`            | `0x2A60` | "figure"                    |
| `VOCAB_FIND`              | `0x2AD7` | "find"                      |
| `VOCAB_FINE`              | `0x2B1E` | "fine"                      |
| `VOCAB_FINISH`            | `0x2B5B` | "finish"                    |
| `VOCAB_FINISHED`          | `0x2B94` | "finished"                  |
| `VOCAB_FIRST`             | `0x2BD7` | "first"                     |
| `VOCAB_FIT`               | `0x2C14` | "fit"                       |
| `VOCAB_FIVE`              | `0x1531` | "five" (alias for 5)        |
| `VOCAB_FOR`               | `0x14E7` | "for" (alias for 4)         |
| `VOCAB_FORTY`             | `0x2C3E` | "forty"                     |
| `VOCAB_FOUR`              | `0x14E7` | "four" (alias for 4)        |
| `VOCAB_FOURTEEN`          | `0x2C7F` | "fourteen"                  |
| `VOCAB_FOURTH`            | `0x2D19` | "fourth"                    |
| `VOCAB_FROM`              | `0x2D74` | "from"                      |
| `VOCAB_FRONT`             | `0x2DBC` | "front"                     |
| `VOCAB_G`                 | `0x2DEB` | "G"                         |
| `VOCAB_GAMES`             | `0x2E28` | "games"                     |
| `VOCAB_GET`               | `0x2E8C` | "get"                       |
| `VOCAB_GETTING`           | `0x2EBA` | "getting"                   |
| `VOCAB_GIVE`              | `0x2F38` | "give"                      |
| `VOCAB_GIVES`             | `0x2F8D` | "gives"                     |
| `VOCAB_GO`                | `0x2FFC` | "go"                        |
| `VOCAB_GOES`              | `0x3031` | "goes"                      |
| `VOCAB_GOING`             | `0x3079` | "going"                     |
| `VOCAB_GOOD`              | `0x30D6` | "good"                      |
| `VOCAB_GOOD_WORK`         | `0x30FA` | "good work"                 |
| `VOCAB_GOODBYE`           | `0x3148` | "goodbye"                   |
| `VOCAB_GOT`               | `0x31A0` | "got"                       |
| `VOCAB_GRAY`              | `0x31D1` | "gray"                      |
| `VOCAB_GREEN`             | `0x321D` | "green"                     |
| `VOCAB_GUESS`             | `0x327E` | "guess"                     |
| `VOCAB_H`                 | `0x32C0` | "H"                         |
| `VOCAB_HAD`               | `0x32EF` | "had"                       |
| `VOCAB_HAND`              | `0x3339` | "hand"                      |
| `VOCAB_HANDHELD_UNIT`     | `0x337F` | "handheld unit"             |
| `VOCAB_HAS`               | `0x3405` | "has"                       |
| `VOCAB_HAVE`              | `0x344A` | "have"                      |
| `VOCAB_HEAD`              | `0x348C` | "head"                      |
| `VOCAB_HEAR`              | `0x34E5` | "hear"                      |
| `VOCAB_HELLO`             | `0x351A` | "hello"                     |
| `VOCAB_HELP`              | `0x3571` | "help"                      |
| `VOCAB_HERE`              | `0x34E5` | "here" (alias for HEAR)     |
| `VOCAB_HIGHER`            | `0x35AE` | "higher"                    |
| `VOCAB_HIT`               | `0x360A` | "hit"                       |
| `VOCAB_HOME`              | `0x363E` | "home"                      |
| `VOCAB_HOW`               | `0x3689` | "how"                       |
| `VOCAB_HUNDRED`           | `0x36EF` | "hundred"                   |
| `VOCAB_HURRY`             | `0x3757` | "hurry"                     |
| `VOCAB_I`                 | `0x3793` | "I"                         |
| `VOCAB_I_WIN`             | `0x37CF` | "I win"                     |
| `VOCAB_IF`                | `0x3850` | "if"                        |
| `VOCAB_IN`                | `0x3872` | "in"                        |
| `VOCAB_INCH`              | `0x38B5` | "inch"                      |
| `VOCAB_INCHES`            | `0x38FA` | "inches"                    |
| `VOCAB_INSTRUCTION`       | `0x394B` | "instruction"               |
| `VOCAB_INSTRUCTIONS`      | `0x39BD` | "instructions"              |
| `VOCAB_IS`                | `0x3A32` | "is"                        |
| `VOCAB_IT`                | `0x3A7A` | "it"                        |
| `VOCAB_J`                 | `0x3AAE` | "J"                         |
| `VOCAB_JOYSTICK`          | `0x3AED` | "joystick"                  |
| `VOCAB_JUST`              | `0x3B4C` | "just"                      |
| `VOCAB_K`                 | `0x3B8A` | "K"                         |
| `VOCAB_KEY`               | `0x3BB9` | "key"                       |
| `VOCAB_KEYBOARD`          | `0x3BE9` | "keyboard"                  |
| `VOCAB_KNOW`              | `0x3C4F` | "know"                      |
| `VOCAB_L`                 | `0x3C8F` | "L"                         |
| `VOCAB_LARGE`             | `0x3CD0` | "large"                     |
| `VOCAB_LARGER`            | `0x3D19` | "larger"                    |
| `VOCAB_LARGEST`           | `0x3D67` | "largest"                   |
| `VOCAB_LAST`              | `0x3DDE` | "last"                      |
| `VOCAB_LEARN`             | `0x3E1E` | "learn"                     |
| `VOCAB_LEFT`              | `0x3E78` | "left"                      |
| `VOCAB_LESS`              | `0x3EB2` | "less"                      |
| `VOCAB_LET`               | `0x3F08` | "let"                       |
| `VOCAB_LIKE`              | `0x3F2F` | "like"                      |
| `VOCAB_LIKES`             | `0x3F6A` | "likes"                     |
| `VOCAB_LINE`              | `0x3FD5` | "line"                      |
| `VOCAB_LOAD`              | `0x404B` | "load"                      |
| `VOCAB_LONG`              | `0x40D3` | "long"                      |
| `VOCAB_LOOK`              | `0x413D` | "look"                      |
| `VOCAB_LOOKS`             | `0x4191` | "looks"                     |
| `VOCAB_LOWER`             | `0x41E7` | "lower"                     |
| `VOCAB_M`                 | `0x4233` | "M"                         |
| `VOCAB_MADE`              | `0x4267` | "made"                      |
| `VOCAB_MAGENTA`           | `0x42AE` | "magenta"                   |
| `VOCAB_MAKE`              | `0x432E` | "make"                      |
| `VOCAB_ME`                | `0x437D` | "me"                        |
| `VOCAB_MEAN`              | `0x43BD` | "mean"                      |
| `VOCAB_MEMORY`            | `0x4405` | "memory"                    |
| `VOCAB_MESSAGE`           | `0x446C` | "message"                   |
| `VOCAB_MESSAGES`          | `0x44D7` | "messages"                  |
| `VOCAB_MIDDLE`            | `0x4551` | "middle"                    |
| `VOCAB_MIGHT`             | `0x4593` | "might"                     |
| `VOCAB_MODULE`            | `0x45DF` | "module"                    |
| `VOCAB_MORE`              | `0x4642` | "more"                      |
| `VOCAB_MOST`              | `0x4693` | "most"                      |
| `VOCAB_MOVE`              | `0x46DF` | "move"                      |
| `VOCAB_MUST`              | `0x473D` | "must"                      |
| `VOCAB_N`                 | `0x4789` | "N"                         |
| `VOCAB_NAME`              | `0x47C0` | "name"                      |
| `VOCAB_NEAR`              | `0x4833` | "near"                      |
| `VOCAB_NEED`              | `0x4880` | "need"                      |
| `VOCAB_NEGATIVE`          | `0x48DC` | "negative"                  |
| `VOCAB_NEXT`              | `0x4959` | "next"                      |
| `VOCAB_NICE_TRY`          | `0x49A5` | "nice try"                  |
| `VOCAB_NINE`              | `0x1664` | "nine" (alias for 9)        |
| `VOCAB_NINETY`            | `0x4A4E` | "ninety"                    |
| `VOCAB_NO`                | `0x3C4F` | "no" (alias for KNOW)       |
| `VOCAB_NOT`               | `0x4AAB` | "not"                       |
| `VOCAB_NOW`               | `0x4ADA` | "now"                       |
| `VOCAB_NUMBER`            | `0x4B20` | "number"                    |
| `VOCAB_O`                 | `0x4B7D` | "O"                         |
| `VOCAB_OF`                | `0x4BBA` | "of"                        |
| `VOCAB_OFF`               | `0x4C13` | "off"                       |
| `VOCAB_OH`                | `0x4B7D` | "oh" (alias for O)          |
| `VOCAB_ON`                | `0x4C41` | "on"                        |
| `VOCAB_ONE`               | `0x1409` | "one" (alias for 1)         |
| `VOCAB_ONLY`              | `0x4C8B` | "only"                      |
| `VOCAB_OR`                | `0x4CDC` | "or"                        |
| `VOCAB_ORDER`             | `0x4D34` | "order"                     |
| `VOCAB_OTHER`             | `0x4D8A` | "other"                     |
| `VOCAB_OUT`               | `0x4DD4` | "out"                       |
| `VOCAB_OVER`              | `0x4E0A` | "over"                      |
| `VOCAB_P`                 | `0x4E66` | "P"                         |
| `VOCAB_PART`              | `0x4E9F` | "part"                      |
| `VOCAB_PARTNER`           | `0x4EE0` | "partner"                   |
| `VOCAB_PARTS`             | `0x4F31` | "parts"                     |
| `VOCAB_PERIOD`            | `0x4F81` | "period"                    |
| `VOCAB_PLAY`              | `0x4FE5` | "play"                      |
| `VOCAB_PLAYS`             | `0x502D` | "plays"                     |
| `VOCAB_PLEASE`            | `0x5093` | "please"                    |
| `VOCAB_POINT`             | `0x50EC` | "point"                     |
| `VOCAB_POSITION`          | `0x5148` | "position"                  |
| `VOCAB_POSITIVE`          | `0x51B3` | "positive"                  |
| `VOCAB_PRESS`             | `0x5231` | "press"                     |
| `VOCAB_PRINT`             | `0x526D` | "print"                     |
| `VOCAB_PRINTER`           | `0x52AA` | "printer"                   |
| `VOCAB_PROBLEM`           | `0x52F9` | "problem"                   |
| `VOCAB_PROBLEMS`          | `0x5360` | "problems"                  |
| `VOCAB_PROGRAM`           | `0x53EE` | "program"                   |
| `VOCAB_PUT`               | `0x5477` | "put"                       |
| `VOCAB_PUTTING`           | `0x54AA` | "putting"                   |
| `VOCAB_Q`                 | `0x5520` | "Q"                         |
| `VOCAB_R`                 | `0x556E` | "R"                         |
| `VOCAB_RANDOMLY`          | `0x55A0` | "randomly"                  |
| `VOCAB_READ_read`         | `0x5652` | "read"                      |
| `VOCAB_READY_TO_START`    | `0x56B3` | "ready to start"            |
| `VOCAB_RECORDER`          | `0x5745` | "recorder"                  |
| `VOCAB_RED`               | `0x57C1` | "red"                       |
| `VOCAB_READ1_red`         | `0x57C1` | "read" (alias for RED)      |
| `VOCAB_REFER`             | `0x5801` | "refer"                     |
| `VOCAB_REMEMBER`          | `0x5861` | "remember"                  |
| `VOCAB_RETURN`            | `0x58CF` | "return"                    |
| `VOCAB_REWIND`            | `0x593A` | "rewind"                    |
| `VOCAB_RIGHT`             | `0x7C38` | "right"                     |
| `VOCAB_ROUND`             | `0x59C2` | "round"                     |
| `VOCAB_S`                 | `0x5A5A` | "S"                         |
| `VOCAB_SAID`              | `0x5AA1` | "said"                      |
| `VOCAB_SAVE`              | `0x5AEF` | "save"                      |
| `VOCAB_SAY`               | `0x5B65` | "say"                       |
| `VOCAB_SAYS`              | `0x3BA2` | "says"                      |
| `VOCAB_SCREEN`            | `0x5BFB` | "screen"                    |
| `VOCAB_SECOND`            | `0x5C5B` | "second"                    |
| `VOCAB_SEE`               | `0x1C86` | "see" (alias for C)         |
| `VOCAB_SEES`              | `0x5CBF` | "sees"                      |
| `VOCAB_SET`               | `0x5D1B` | "set"                       |
| `VOCAB_SEVEN`             | `0x15E8` | "seven" (alias for 7)       |
| `VOCAB_SEVENTY`           | `0x5D50` | "seventy"                   |
| `VOCAB_SHAPE`             | `0x5DA5` | "shape"                     |
| `VOCAB_SHAPES`            | `0x5DDE` | "shapes"                    |
| `VOCAB_SHIFT`             | `0x5E27` | "shift"                     |
| `VOCAB_SHORT`             | `0x5E5C` | "short"                     |
| `VOCAB_SHORTER`           | `0x5EA5` | "shorter"                   |
| `VOCAB_SHOULD`            | `0x5F24` | "should"                    |
| `VOCAB_SIDE`              | `0x5F6D` | "side"                      |
| `VOCAB_SIDES`             | `0x5FC8` | "sides"                     |
| `VOCAB_SIX`               | `0x15A8` | "six" (alias for 6)         |
| `VOCAB_SIXTY`             | `0x601A` | "sixty"                     |
| `VOCAB_SMALL`             | `0x6070` | "small"                     |
| `VOCAB_SMALLER`           | `0x60AE` | "smaller"                   |
| `VOCAB_SMALLEST`          | `0x60F1` | "smallest"                  |
| `VOCAB_SO`                | `0x6153` | "so"                        |
| `VOCAB_SOME`              | `0x6197` | "some"                      |
| `VOCAB_SORRY`             | `0x61C6` | "sorry"                     |
| `VOCAB_SPACE`             | `0x6226` | "space"                     |
| `VOCAB_SPACES`            | `0x625D` | "spaces"                    |
| `VOCAB_SPELL`             | `0x62CC` | "spell"                     |
| `VOCAB_SQUARE`            | `0x6333` | "square"                    |
| `VOCAB_START`             | `0x637C` | "start"                     |
| `VOCAB_STEP`              | `0x63C5` | "step"                      |
| `VOCAB_STOP`              | `0x63F7` | "stop"                      |
| `VOCAB_SUM`               | `0x6197` | "sum" (alias for SOME)      |
| `VOCAB_SUPPOSED`          | `0x6423` | "supposed"                  |
| `VOCAB_SUPPOSED_TO`       | `0x6489` | "supposed to"               |
| `VOCAB_SURE`              | `0x64F4` | "sure"                      |
| `VOCAB_T`                 | `0x6551` | "T"                         |
| `VOCAB_TAKE`              | `0x658B` | "take"                      |
| `VOCAB_TEEN`              | `0x65BF` | "-teen"                     |
| `VOCAB_TELL`              | `0x6603` | "tell"                      |
| `VOCAB_TEN`               | `0x664E` | "ten"                       |
| `VOCAB_TEXAS_INSTRUMENTS` | `0x6696` | "Texas Instruments"         |
| `VOCAB_THAN`              | `0x675B` | "than"                      |
| `VOCAB_THAT`              | `0x67B6` | "that"                      |
| `VOCAB_THAT_IS_INCORRECT` | `0x6816` | "that is incorrect"         |
| `VOCAB_THAT_IS_RIGHT`     | `0x68FE` | "that is right"             |
| `VOCAB_THE1_the`          | `0x69B6` | "the" (short)               |
| `VOCAB_THE_thee`          | `0x6974` | "the" (long)                |
| `VOCAB_THEIR`             | `0x6A72` | "their"                     |
| `VOCAB_THEN`              | `0x69E1` | "then"                      |
| `VOCAB_THERE`             | `0x6A72` | "there" (alias for THEIR)   |
| `VOCAB_THESE`             | `0x6ADE` | "these"                     |
| `VOCAB_THEY`              | `0x6B47` | "they"                      |
| `VOCAB_THING`             | `0x6BA0` | "thing"                     |
| `VOCAB_THINGS`            | `0x6C0F` | "things"                    |
| `VOCAB_THINK`             | `0x6C73` | "think"                     |
| `VOCAB_THIRD`             | `0x6CBC` | "third"                     |
| `VOCAB_THIRTEEN`          | `0x6D11` | "thirteen"                  |
| `VOCAB_THIRTY`            | `0x6DA2` | "thirty"                    |
| `VOCAB_THIS`              | `0x6DDE` | "this"                      |
| `VOCAB_THREE`             | `0x149A` | "three" (alias for 3)       |
| `VOCAB_THREW`             | `0x6E26` | "threw"                     |
| `VOCAB_THROUGH`           | `0x6E26` | "through" (alias for THREW) |
| `VOCAB_TIME`              | `0x6E69` | "time"                      |
| `VOCAB_TO`                | `0x145C` | "to" (alias for 2)          |
| `VOCAB_TOGETHER`          | `0x6EB0` | "together"                  |
| `VOCAB_TONE`              | `0x6F1F` | "tone"                      |
| `VOCAB_TOO`               | `0x145C` | "too" (alias for 2)         |
| `VOCAB_TOP`               | `0x6F8D` | "top"                       |
| `VOCAB_TRY`               | `0x6FBB` | "try"                       |
| `VOCAB_TRY_AGAIN`         | `0x700F` | "try again"                 |
| `VOCAB_TURN`              | `0x7092` | "turn"                      |
| `VOCAB_TWELVE`            | `0x70CE` | "twelve"                    |
| `VOCAB_TWENTY`            | `0x7119` | "twenty"                    |
| `VOCAB_TWO`               | `0x145C` | "two" (alias for 2)         |
| `VOCAB_TYPE`              | `0x7170` | "type"                      |
| `VOCAB_U`                 | `0x71BE` | "U"                         |
| `VOCAB_UHOH`              | `0x71F4` | "uh-oh"                     |
| `VOCAB_UNDER`             | `0x7245` | "under"                     |
| `VOCAB_UNDERSTAND`        | `0x729D` | "understand"                |
| `VOCAB_UNTIL`             | `0x732F` | "until"                     |
| `VOCAB_UP`                | `0x739F` | "up"                        |
| `VOCAB_UPPER`             | `0x73C3` | "upper"                     |
| `VOCAB_USE`               | `0x7403` | "use"                       |
| `VOCAB_V`                 | `0x7449` | "V"                         |
| `VOCAB_VARY`              | `0x7487` | "vary"                      |
| `VOCAB_VERY`              | `0x74DA` | "very"                      |
| `VOCAB_W`                 | `0x7520` | "W"                         |
| `VOCAB_WAIT`              | `0x759D` | "wait"                      |
| `VOCAB_WANT`              | `0x75DF` | "want"                      |
| `VOCAB_WANTS`             | `0x7621` | "wants"                     |
| `VOCAB_WAY`               | `0x76B0` | "way"                       |
| `VOCAB_WE`                | `0x767D` | "we"                        |
| `VOCAB_WEIGH`             | `0x76B0` | "weigh" (alias for WAY)     |
| `VOCAB_WEIGHT`            | `0x759D` | "weight" (alias for WAIT)   |
| `VOCAB_WELL`              | `0x7717` | "well"                      |
| `VOCAB_WERE`              | `0x775D` | "were"                      |
| `VOCAB_WHAT`              | `0x77BC` | "what"                      |
| `VOCAB_WHAT_WAS_THAT`     | `0x77E9` | "what was that"             |
| `VOCAB_WHEN`              | `0x7875` | "when"                      |
| `VOCAB_WHERE`             | `0x78AB` | "where"                     |
| `VOCAB_WHICH`             | `0x78F4` | "which"                     |
| `VOCAB_WHITE`             | `0x7924` | "white"                     |
| `VOCAB_WHO`               | `0x7969` | "who"                       |
| `VOCAB_WHY`               | `0x79B4` | "why"                       |
| `VOCAB_WILL`              | `0x7A11` | "will"                      |
| `VOCAB_WITH`              | `0x7A6B` | "with"                      |
| `VOCAB_WON`               | `0x1409` | "won" (alias for 1)         |
| `VOCAB_WORD`              | `0x7AAB` | "word"                      |
| `VOCAB_WORDS`             | `0x7B0A` | "words"                     |
| `VOCAB_WORK`              | `0x7B75` | "work"                      |
| `VOCAB_WORKING`           | `0x7BBC` | "working"                   |
| `VOCAB_WRITE`             | `0x7C38` | "write" (alias for RIGHT)   |
| `VOCAB_X`                 | `0x7C8D` | "X"                         |
| `VOCAB_Y`                 | `0x7CB2` | "Y"                         |
| `VOCAB_YELLOW`            | `0x7CF8` | "yellow"                    |
| `VOCAB_YES`               | `0x7D58` | "yes"                       |
| `VOCAB_YET`               | `0x7D99` | "yet"                       |
| `VOCAB_YOU`               | `0x71BE` | "you" (alias for U)         |
| `VOCAB_YOU_WIN`           | `0x7DDB` | "you win"                   |
| `VOCAB_YOUR`              | `0x7E4D` | "your"                      |
| `VOCAB_Z`                 | `0x7E99` | "Z"                         |
| `VOCAB_ZERO`              | `0x13C3` | "zero" (alias for 0)        |

## Source

These constants are derived from the TI-99/4A speech synthesizer ROM's
resident vocabulary table, originally documented in
`../fcmd/fcsdk/vocab.h`. The values are internal LPC data addresses passed to
`speech_say_vocab()` and related speech API functions.

## Implementation

The enum constants are built into the compiler — no user source enum
definitions are needed. They are available in any Expanse source file
without an `extern` declaration or `#include`.

Constants share the global namespace with functions and variables. If a
user-defined function or global has the same name as a `VOCAB_*` constant, the
compiler reports an error at compile time.
