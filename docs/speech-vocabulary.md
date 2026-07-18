# Speech Vocabulary

Expanse provides a predefined set of `VOCAB_*` enum constants matching the
TI-99/4A speech synthesizer's resident vocabulary ROM addresses. Use these
constants with the `speech_say_vocab()` API to make the speech synthesizer
speak words and phrases without loading custom LPC data.

## Usage

```c
int main(char* args) {
    if (speech_detect()) {
        speech_say_vocab(VOCAB_HELLO);
        speech_wait();
        speech_say_vocab(VOCAB_GOODBYE);
        speech_wait();
    }
    return 0;
}
```

## Constants

Values are LPC data addresses in the speech synthesizer ROM (`>1000`-`>7FFF`
address range), referenced by `speech_say_vocab` and related FC API calls.

| Constant                  | Value    | Phrase                  |
| ------------------------- | -------- | ----------------------- |
| `VOCAB_0`                 | `0x13C3` | "zero"                  |
| `VOCAB_1`                 | `0x1409` | "one"                   |
| `VOCAB_2`                 | `0x145C` | "two"                   |
| `VOCAB_3`                 | `0x149A` | "three"                 |
| `VOCAB_4`                 | `0x14E7` | "four"                  |
| `VOCAB_5`                 | `0x1531` | "five"                  |
| `VOCAB_6`                 | `0x15A8` | "six"                   |
| `VOCAB_7`                 | `0x15E8` | "seven"                 |
| `VOCAB_8`                 | `0x1637` | "eight"                 |
| `VOCAB_9`                 | `0x1664` | "nine"                  |
| `VOCAB_A_ay`              | `0x16E4` | "A" (long A)            |
| `VOCAB_A1_uh`             | `0x1700` | "A" (short A)           |
| `VOCAB_ABOUT`             | `0x1714` | "about"                 |
| `VOCAB_AFTER`             | `0x1769` | "after"                 |
| `VOCAB_AGAIN`             | `0x17A5` | "again"                 |
| `VOCAB_ALL`               | `0x1807` | "all"                   |
| `VOCAB_AM`                | `0x1830` | "am"                    |
| `VOCAB_AN`                | `0x1876` | "an"                    |
| `VOCAB_AND`               | `0x18AC` | "and"                   |
| `VOCAB_ANSWER`            | `0x1913` | "answer"                |
| `VOCAB_ANY`               | `0x1962` | "any"                   |
| `VOCAB_ARE`               | `0x556E` | "are"                   |
| `VOCAB_AS`                | `0x19A7` | "as"                    |
| `VOCAB_ASSUME`            | `0x19E8` | "assume"                |
| `VOCAB_AT`                | `0x1A25` | "at"                    |
| `VOCAB_B`                 | `0x1A42` | "B"                     |
| `VOCAB_BACK`              | `0x1A64` | "back"                  |
| `VOCAB_BASE`              | `0x1A8F` | "base"                  |
| `VOCAB_BE`                | `0x1A42` | "be" (alias for B)      |
| `VOCAB_BETWEEN`           | `0x1ADE` | "between"               |
| `VOCAB_BLACK`             | `0x1B47` | "black"                 |
| `VOCAB_BLUE`              | `0x1B8A` | "blue"                  |
| `VOCAB_BOTH`              | `0x1BB6` | "both"                  |
| `VOCAB_BOTTOM`            | `0x1BEA` | "bottom"                |
| `VOCAB_BUT`               | `0x1C20` | "but"                   |
| `VOCAB_BUY`               | `0x1C48` | "buy"                   |
| `VOCAB_BYE`               | `0x1C48` | "bye" (alias for BUY)   |
| `VOCAB_C`                 | `0x1C86` | "C"                     |
| `VOCAB_CAN`               | `0x1CD9` | "can"                   |
| `VOCAB_CASSETTE`          | `0x1D10` | "cassette"              |
| `VOCAB_CENTER`            | `0x1D47` | "center"                |
| `VOCAB_CHECK`             | `0x1D82` | "check"                 |
| `VOCAB_CHOICE`            | `0x1DA2` | "choice"                |
| `VOCAB_CLEAR`             | `0x1DE6` | "clear"                 |
| `VOCAB_COLOR`             | `0x1E20` | "color"                 |
| `VOCAB_COME`              | `0x1E54` | "come"                  |
| `VOCAB_COMES`             | `0x1E87` | "comes"                 |
| `VOCAB_COMMA`             | `0x1EDE` | "comma"                 |
| `VOCAB_COMMAND`           | `0x1F1A` | "command"               |
| `VOCAB_COMPLETE`          | `0x1F71` | "complete"              |
| `VOCAB_COMPLETED`         | `0x1FCD` | "completed"             |
| `VOCAB_COMPUTER`          | `0x2034` | "computer"              |
| `VOCAB_CONNECTED`         | `0x208B` | "connected"             |
| `VOCAB_CONSOLE`           | `0x20F3` | "console"               |
| `VOCAB_CORRECT`           | `0x213C` | "correct"               |
| `VOCAB_COURSE`            | `0x2182` | "course"                |
| `VOCAB_CYAN`              | `0x21C0` | "cyan"                  |
| `VOCAB_D`                 | `0x2203` | "D"                     |
| `VOCAB_DATA`              | `0x223C` | "data"                  |
| `VOCAB_DECIDE`            | `0x2294` | "decide"                |
| `VOCAB_DEVICE`            | `0x22FD` | "device"                |
| `VOCAB_DID`               | `0x2366` | "did"                   |
| `VOCAB_DIFFERENT`         | `0x23C4` | "different"             |
| `VOCAB_DISKETTE`          | `0x242D` | "diskette"              |
| `VOCAB_DO`                | `0x2480` | "do"                    |
| `VOCAB_DOES`              | `0x24B3` | "does"                  |
| `VOCAB_DOING`             | `0x24EA` | "doing"                 |
| `VOCAB_DONE`              | `0x253E` | "done"                  |
| `VOCAB_DOUBLE`            | `0x2599` | "double"                |
| `VOCAB_DOWN`              | `0x25D3` | "down"                  |
| `VOCAB_DRAW`              | `0x2612` | "draw"                  |
| `VOCAB_DRAWING`           | `0x2668` | "drawing"               |
| `VOCAB_E`                 | `0x26CB` | "E"                     |
| `VOCAB_EACH`              | `0x26F0` | "each"                  |
| `VOCAB_EIGHT`             | `0x1637` | "eight" (alias for 8)   |
| `VOCAB_EIGHTY`            | `0x2723` | "eighty"                |
| `VOCAB_ELEVEN`            | `0x2579` | "eleven"                |
| `VOCAB_ELSE`              | `0x27B6` | "else"                  |
| `VOCAB_END`               | `0x27F5` | "end"                   |
| `VOCAB_ENDS`              | `0x2866` | "ends"                  |
| `VOCAB_ENTER`             | `0x28AD` | "enter"                 |
| `VOCAB_ERROR`             | `0x28EF` | "error"                 |
| `VOCAB_EXACTLY`           | `0x2937` | "exactly"               |
| `VOCAB_EYE`               | `0x3793` | "eye"                   |
| `VOCAB_F`                 | `0x299F` | "F"                     |
| `VOCAB_FIFTEEN`           | `0x29C2` | "fifteen"               |
| `VOCAB_FIFTY`             | `0x2A1D` | "fifty"                 |
| `VOCAB_FIGURE`            | `0x2A60` | "figure"                |
| `VOCAB_FIND`              | `0x2AD7` | "find"                  |
| `VOCAB_FINE`              | `0x2B1E` | "fine"                  |
| `VOCAB_FINISH`            | `0x2B5B` | "finish"                |
| `VOCAB_FINISHED`          | `0x2B94` | "finished"              |
| `VOCAB_FIRST`             | `0x2BD7` | "first"                 |
| `VOCAB_FIT`               | `0x2C14` | "fit"                   |
| `VOCAB_FIVE`              | `0x1531` | "five" (alias for 5)    |
| `VOCAB_FOR`               | `0x14E7` | "for" (alias for 4)     |
| `VOCAB_FORTY`             | `0x2C3E` | "forty"                 |
| `VOCAB_FOUR`              | `0x14E7` | "four" (alias for 4)    |
| `VOCAB_FOURTEEN`          | `0x2C7F` | "fourteen"              |
| `VOCAB_FOURTH`            | `0x2D19` | "fourth"                |
| `VOCAB_FROM`              | `0x2D74` | "from"                  |
| `VOCAB_FRONT`             | `0x2DBC` | "front"                 |
| `VOCAB_G`                 | `0x2DEB` | "G"                     |
| `VOCAB_GAMES`             | `0x2E28` | "games"                 |
| `VOCAB_GET`               | `0x2E8C` | "get"                   |
| `VOCAB_GETTING`           | `0x2EBA` | "getting"               |
| `VOCAB_GIVE`              | `0x2F38` | "give"                  |
| `VOCAB_GIVES`             | `0x2F8D` | "gives"                 |
| `VOCAB_GO`                | `0x2FFC` | "go"                    |
| `VOCAB_GOES`              | `0x3031` | "goes"                  |
| `VOCAB_GOING`             | `0x3079` | "going"                 |
| `VOCAB_GOOD`              | `0x30D6` | "good"                  |
| `VOCAB_GOOD_WORK`         | `0x30FA` | "good work"             |
| `VOCAB_GOODBYE`           | `0x3148` | "goodbye"               |
| `VOCAB_GOT`               | `0x31A0` | "got"                   |
| `VOCAB_GRAY`              | `0x31D1` | "gray"                  |
| `VOCAB_GREEN`             | `0x321D` | "green"                 |
| `VOCAB_GUESS`             | `0x327E` | "guess"                 |
| `VOCAB_H`                 | `0x32C0` | "H"                     |
| `VOCAB_HAD`               | `0x32EF` | "had"                   |
| `VOCAB_HAND`              | `0x3339` | "hand"                  |
| `VOCAB_HANDHELD_UNIT`     | `0x337F` | "handheld unit"         |
| `VOCAB_HAS`               | `0x3405` | "has"                   |
| `VOCAB_HAVE`              | `0x344A` | "have"                  |
| `VOCAB_HEAD`              | `0x348C` | "head"                  |
| `VOCAB_HEAR`              | `0x34E5` | "hear"                  |
| `VOCAB_HELLO`             | `0x351A` | "hello"                 |
| `VOCAB_HELP`              | `0x3571` | "help"                  |
| `VOCAB_HERE`              | `0x34E5` | "here" (alias for HEAR) |
| `VOCAB_HIGHER`            | `0x35AE` | "higher"                |
| `VOCAB_HIT`               | `0x360A` | "hit"                   |
| `VOCAB_HOME`              | `0x363E` | "home"                  |
| `VOCAB_HOW`               | `0x3689` | "how"                   |
| `VOCAB_HUNDRED`           | `0x36EF` | "hundred"               |
| `VOCAB_HURRY`             | `0x3757` | "hurry"                 |
| `VOCAB_I`                 | `0x3793` | "I" (alias for EYE)     |
| `VOCAB_IDEA`              | `0x37E3` | "idea"                  |
| `VOCAB_IF`                | `0x382F` | "if"                    |
| `VOCAB_IN`                | `0x386A` | "in"                    |
| `VOCAB_INCH`              | `0x3895` | "inch"                  |
| `VOCAB_INCHES`            | `0x38C2` | "inches"                |
| `VOCAB_INPUT`             | `0x38F8` | "input"                 |
| `VOCAB_IS`                | `0x5538` | "is"                    |
| `VOCAB_IT`                | `0x5538` | "it" (alias for IS)     |
| `VOCAB_J`                 | `0x3956` | "J"                     |
| `VOCAB_K`                 | `0x3982` | "K"                     |
| `VOCAB_KEY`               | `0x39F4` | "key"                   |
| `VOCAB_KEYS`              | `0x39A0` | "keys" (alias for K)    |
| `VOCAB_L`                 | `0x3A5E` | "L"                     |
| `VOCAB_LARGE`             | `0x3AF4` | "large"                 |
| `VOCAB_LEFT`              | `0x3B20` | "left"                  |
| `VOCAB_LESS`              | `0x3B6D` | "less"                  |
| `VOCAB_LET`               | `0x3B9A` | "let"                   |
| `VOCAB_LETTER`            | `0x3BD2` | "letter"                |
| `VOCAB_LIKE`              | `0x3BFA` | "like"                  |
| `VOCAB_LINE`              | `0x3C38` | "line"                  |
| `VOCAB_LINES`             | `0x3C6C` | "lines"                 |
| `VOCAB_M`                 | `0x3CA0` | "M"                     |
| `VOCAB_MADE`              | `0x3CD6` | "made"                  |
| `VOCAB_MAKE`              | `0x3D0B` | "make"                  |
| `VOCAB_MAN`               | `0x3D40` | "man"                   |
| `VOCAB_MANY`              | `0x3D8A` | "many"                  |
| `VOCAB_MATCH`             | `0x3DDC` | "match"                 |
| `VOCAB_MAY`               | `0x3E83` | "may"                   |
| `VOCAB_ME`                | `0x3EB3` | "me"                    |
| `VOCAB_MENU`              | `0x3EE9` | "menu"                  |
| `VOCAB_MIDDLE`            | `0x3F38` | "middle"                |
| `VOCAB_MISTAKE`           | `0x3F80` | "mistake"               |
| `VOCAB_MODE`              | `0x3FBE` | "mode"                  |
| `VOCAB_MORE`              | `0x3FFC` | "more"                  |
| `VOCAB_MOST`              | `0x4035` | "most"                  |
| `VOCAB_MOVE`              | `0x406C` | "move"                  |
| `VOCAB_MR`                | `0x40CA` | "Mister"                |
| `VOCAB_MRS`               | `0x40E8` | "Misses"                |
| `VOCAB_MUCH`              | `0x4133` | "much"                  |
| `VOCAB_MUST`              | `0x4175` | "must"                  |
| `VOCAB_MY`                | `0x41A9` | "my"                    |
| `VOCAB_N`                 | `0x41F1` | "N"                     |
| `VOCAB_NAME`              | `0x421E` | "name"                  |
| `VOCAB_NEAR`              | `0x4262` | "near"                  |
| `VOCAB_NEED`              | `0x4293` | "need"                  |
| `VOCAB_NEXT`              | `0x42C1` | "next"                  |
| `VOCAB_NINE`              | `0x1664` | "nine" (alias for 9)    |
| `VOCAB_NINETY`            | `0x42F7` | "ninety"                |
| `VOCAB_NO`                | `0x434E` | "no"                    |
| `VOCAB_NOT`               | `0x438F` | "not"                   |
| `VOCAB_NOTHING`           | `0x43C6` | "nothing"               |
| `VOCAB_NOW`               | `0x4418` | "now"                   |
| `VOCAB_NUMBER`            | `0x4467` | "number"                |
| `VOCAB_OF`                | `0x44BB` | "of"                    |
| `VOCAB_OFF`               | `0x44F4` | "off"                   |
| `VOCAB_OK`                | `0x4516` | "OK"                    |
| `VOCAB_OLD`               | `0x4575` | "old"                   |
| `VOCAB_ON`                | `0x45B2` | "on"                    |
| `VOCAB_ONE`               | `0x1409` | "one" (alias for 1)     |
| `VOCAB_ONLY`              | `0x45EA` | "only"                  |
| `VOCAB_OPEN`              | `0x4623` | "open"                  |
| `VOCAB_OR`                | `0x466C` | "or"                    |
| `VOCAB_ORDER`             | `0x4699` | "order"                 |
| `VOCAB_OUTPUT`            | `0x46DA` | "output"                |
| `VOCAB_P`                 | `0x4745` | "P"                     |
| `VOCAB_PAGE`              | `0x4770` | "page"                  |
| `VOCAB_PART`              | `0x47A0` | "part"                  |
| `VOCAB_PASS`              | `0x47F2` | "pass"                  |
| `VOCAB_PERCENT`           | `0x4824` | "percent"               |
| `VOCAB_PICTURE`           | `0x485E` | "picture"               |
| `VOCAB_PLAY`              | `0x48BA` | "play"                  |
| `VOCAB_PLEASE`            | `0x490E` | "please"                |
| `VOCAB_POINT`             | `0x4957` | "point"                 |
| `VOCAB_PRESS`             | `0x498D` | "press"                 |
| `VOCAB_PUT`               | `0x49D4` | "put"                   |
| `VOCAB_Q`                 | `0x4A1C` | "Q"                     |
| `VOCAB_QUESTION`          | `0x4A48` | "question"              |
| `VOCAB_R`                 | `0x4A99` | "R"                     |
| `VOCAB_READ`              | `0x4ACF` | "read"                  |
| `VOCAB_READY`             | `0x4B25` | "ready"                 |
| `VOCAB_RECORD`            | `0x4B64` | "record"                |
| `VOCAB_RED`               | `0x4BA5` | "red"                   |
| `VOCAB_REMEMBER`          | `0x4BEA` | "remember"              |
| `VOCAB_REST`              | `0x4C3A` | "rest"                  |
| `VOCAB_RETURN`            | `0x4C73` | "return"                |
| `VOCAB_RIGHT`             | `0x4CD2` | "right"                 |
| `VOCAB_S`                 | `0x4D41` | "S"                     |
| `VOCAB_SAID`              | `0x4D7A` | "said"                  |
| `VOCAB_SAME`              | `0x4DAA` | "same"                  |
| `VOCAB_SAVE`              | `0x4DE4` | "save"                  |
| `VOCAB_SAY`               | `0x4E30` | "say"                   |
| `VOCAB_SCREEN`            | `0x4E86` | "screen"                |
| `VOCAB_SECOND`            | `0x4EC5` | "second"                |
| `VOCAB_SEE`               | `0x4F11` | "see"                   |
| `VOCAB_SELECT`            | `0x4F44` | "select"                |
| `VOCAB_SELECTION`         | `0x4F86` | "selection"             |
| `VOCAB_SEVEN`             | `0x15E8` | "seven" (alias for 7)   |
| `VOCAB_SEVENTY`           | `0x4FE7` | "seventy"               |
| `VOCAB_SHE`               | `0x5024` | "she"                   |
| `VOCAB_SHOULD`            | `0x5067` | "should"                |
| `VOCAB_SHOW`              | `0x50A7` | "show"                  |
| `VOCAB_SIDE`              | `0x50FB` | "side"                  |
| `VOCAB_SIX`               | `0x15A8` | "six" (alias for 6)     |
| `VOCAB_SIXTY`             | `0x5132` | "sixty"                 |
| `VOCAB_SMALL`             | `0x516B` | "small"                 |
| `VOCAB_SO`                | `0x51A3` | "so"                    |
| `VOCAB_SOME`              | `0x51DE` | "some"                  |
| `VOCAB_SOUND`             | `0x5215` | "sound"                 |
| `VOCAB_SPACE`             | `0x5264` | "space"                 |
| `VOCAB_SPELL`             | `0x5287` | "spell"                 |
| `VOCAB_START`             | `0x52B8` | "start"                 |
| `VOCAB_STILL`             | `0x52F1` | "still"                 |
| `VOCAB_STOP`              | `0x532F` | "stop"                  |
| `VOCAB_STORE`             | `0x5370` | "store"                 |
| `VOCAB_SUB`               | `0x53AE` | "sub"                   |
| `VOCAB_SUCH`              | `0x53ED` | "such"                  |
| `VOCAB_T`                 | `0x5423` | "T"                     |
| `VOCAB_TAKE`              | `0x5452` | "take"                  |
| `VOCAB_TELL`              | `0x5487` | "tell"                  |
| `VOCAB_TEN`               | `0x54D3` | "ten"                   |
| `VOCAB_TEXAS_INSTRUMENTS` | `0x54EE` | "Texas Instruments"     |
| `VOCAB_THAN`              | `0x5577` | "than"                  |
| `VOCAB_THAT`              | `0x55C6` | "that"                  |
| `VOCAB_THE`               | `0x55F4` | "the"                   |
| `VOCAB_THEIR`             | `0x5620` | "their"                 |
| `VOCAB_THEM`              | `0x5662` | "them"                  |
| `VOCAB_THEN`              | `0x56B9` | "then"                  |
| `VOCAB_THERE`             | `0x56F8` | "there"                 |
| `VOCAB_THESE`             | `0x5738` | "these"                 |
| `VOCAB_THEY`              | `0x5782` | "they"                  |
| `VOCAB_THINK`             | `0x57C9` | "think"                 |
| `VOCAB_THIRD`             | `0x580C` | "third"                 |
| `VOCAB_THIRTEEN`          | `0x5848` | "thirteen"              |
| `VOCAB_THIRTY`            | `0x5898` | "thirty"                |
| `VOCAB_THIS`              | `0x58D9` | "this"                  |
| `VOCAB_THOSE`             | `0x5914` | "those"                 |
| `VOCAB_THOUSAND`          | `0x5967` | "thousand"              |
| `VOCAB_THREE`             | `0x149A` | "three" (alias for 3)   |
| `VOCAB_THROUGH`           | `0x59BB` | "through"               |
| `VOCAB_TIME`              | `0x5A18` | "time"                  |
| `VOCAB_TO`                | `0x5A5B` | "to"                    |
| `VOCAB_TODAY`             | `0x5AA4` | "today"                 |
| `VOCAB_TOGETHER`          | `0x5AD5` | "together"              |
| `VOCAB_TOO`               | `0x5B1D` | "too"                   |
| `VOCAB_TOP`               | `0x5B53` | "top"                   |
| `VOCAB_TOUCH`             | `0x5B8A` | "touch"                 |
| `VOCAB_TRY`               | `0x5BCE` | "try"                   |
| `VOCAB_TURN`              | `0x5C0D` | "turn"                  |
| `VOCAB_TWO`               | `0x145C` | "two" (alias for 2)     |
| `VOCAB_U`                 | `0x5C43` | "U"                     |
| `VOCAB_UNDER`             | `0x5C6E` | "under"                 |
| `VOCAB_UNDERSTAND`        | `0x5CA9` | "underst&"              |
| `VOCAB_UP`                | `0x5D22` | "up"                    |
| `VOCAB_US`                | `0x5D52` | "us"                    |
| `VOCAB_USE`               | `0x5D9D` | "use"                   |
| `VOCAB_V`                 | `0x5DD4` | "V"                     |
| `VOCAB_VERY`              | `0x5E18` | "very"                  |
| `VOCAB_W`                 | `0x5E70` | "W"                     |
| `VOCAB_WANT`              | `0x5ECE` | "want"                  |
| `VOCAB_WAS`               | `0x5F1D` | "was"                   |
| `VOCAB_WAY`               | `0x5F52` | "way"                   |
| `VOCAB_WE`                | `0x5F8B` | "we"                    |
| `VOCAB_WELL`              | `0x5FB1` | "well"                  |
| `VOCAB_WERE`              | `0x6014` | "were"                  |
| `VOCAB_WHAT`              | `0x605E` | "what"                  |
| `VOCAB_WHEN`              | `0x6092` | "when"                  |
| `VOCAB_WHERE`             | `0x60CC` | "where"                 |
| `VOCAB_WHETHER`           | `0x610C` | "whether"               |
| `VOCAB_WHICH`             | `0x6146` | "which"                 |
| `VOCAB_WHITE`             | `0x6185` | "white"                 |
| `VOCAB_WHO`               | `0x61C6` | "who"                   |
| `VOCAB_WILL`              | `0x6202` | "will"                  |
| `VOCAB_WITH`              | `0x624A` | "with"                  |
| `VOCAB_WORD`              | `0x628E` | "word"                  |
| `VOCAB_WORDS`             | `0x62CA` | "words"                 |
| `VOCAB_WORK`              | `0x6309` | "work"                  |
| `VOCAB_WOULD`             | `0x6344` | "would"                 |
| `VOCAB_WRITE`             | `0x6384` | "write"                 |
| `VOCAB_WRONG`             | `0x63D0` | "wrong"                 |
| `VOCAB_X`                 | `0x6410` | "X"                     |
| `VOCAB_Y`                 | `0x6442` | "Y"                     |
| `VOCAB_YELLOW`            | `0x6480` | "yellow"                |
| `VOCAB_YES`               | `0x64CA` | "yes"                   |
| `VOCAB_YOU`               | `0x6513` | "you"                   |
| `VOCAB_Z`                 | `0x654C` | "Z"                     |
| `VOCAB_ZERO`              | `0x13C3` | "zero" (alias for 0)    |
